package com.cit.erp.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Sends the student-visible data to the student portal server after each save, and pulls the
 * changes staff made in the portal. The sync key is stored encrypted. The server may use a
 * self-signed certificate, so the HOD confirms its fingerprint once; every later sync refuses
 * any server whose certificate does not match.
 */
public final class PortalSync implements AutoCloseable {
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final long DEBOUNCE_MS = 3000;
    private static final Pattern FINGERPRINT = Pattern.compile("^([0-9A-F]{2}:){31}[0-9A-F]{2}$");

    private final Db db;
    private final SettingsService settings;
    private final StaffService staff;
    private final PortalQueue queue;
    private final SecretBox secrets;
    private final Path configFile;

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "portal-sync");
        t.setDaemon(true);
        return t;
    });
    private ScheduledFuture<?> debounce;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean queued = false;

    public PortalSync(Db db, SettingsService settings, StaffService staff, PortalQueue queue, SecretBox secrets, Path dataDir) {
        this.db = db;
        this.settings = settings;
        this.staff = staff;
        this.queue = queue;
        this.secrets = secrets;
        this.configFile = dataDir.resolve("portal.json");
    }

    /* ------------------------------- config file ------------------------------ */

    private Map<String, Object> readConfig() {
        try {
            return Json.parseObject(Files.readString(configFile));
        } catch (IOException e) {
            return new LinkedHashMap<>();
        }
    }

    private synchronized void writeConfig(Map<String, Object> cfg) {
        try {
            Files.writeString(configFile, Json.stringify(cfg));
        } catch (IOException e) {
            throw new ErpException("Could not save the portal settings: " + e.getMessage(), e);
        }
    }

    private String readSyncKey(Map<String, Object> cfg) {
        if (!V.truthy(cfg.get("syncKeyEnc"))) return "";
        try {
            String plain = secrets.decrypt(Base64.getDecoder().decode((String) cfg.get("syncKeyEnc")));
            return plain == null ? "" : plain;
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    /* ---------------------------------- addresses ---------------------------------- */

    /** A domain address uses a public certificate (checked normally); an IP address uses a pinned fingerprint. */
    static boolean isPublicHost(String origin) {
        String host = URI.create(origin).getHost();
        boolean isIp = host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$") || host.contains(":");
        return !isIp && !host.equals("localhost");
    }

    /** Accepts only https://address[:port] and returns the origin, e.g. https://192.168.43.1:8443. */
    static String normalizeUrl(Object input) {
        URI uri;
        try {
            uri = new URI(V.trim(input));
        } catch (java.net.URISyntaxException e) {
            throw new ErpException("Enter an address like https://192.168.43.1:8443");
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            throw new ErpException("Enter an address like https://192.168.43.1:8443");
        }
        if (!uri.getScheme().equalsIgnoreCase("https")) {
            throw new ErpException("The address must start with https:// and include the server address.");
        }
        return "https://" + uri.getHost().toLowerCase() + ":" + (uri.getPort() > 0 ? uri.getPort() : 8443);
    }

    /* ------------------------------------ HTTPS ------------------------------------ */

    private static String fingerprintOf(X509Certificate cert) throws CertificateException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < digest.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format("%02X", digest[i]));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new CertificateException(e);
        }
    }

    /** Trust manager that records the server's fingerprint and, when one is expected, refuses any other. */
    private static final class PinningTrustManager implements X509TrustManager {
        final String expected;
        String seen;
        boolean mismatch;

        PinningTrustManager(String expected) {
            this.expected = expected;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("Client certificates are not used");
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            seen = fingerprintOf(chain[0]);
            if (expected != null && !expected.isEmpty() && !expected.equals(seen)) {
                mismatch = true;
                throw new CertificateException("Certificate fingerprint does not match");
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    private static final class Reply {
        Map<String, Object> data;
        String fingerprint;
    }

    /**
     * Connects, checks the certificate, then sends the request. For a pinned server the handshake
     * fails on a wrong fingerprint, so the body is never sent to the wrong server.
     */
    private Reply request(String origin, String path, String method, Map<String, String> headers, String body,
                          String expectedFingerprint, boolean publicCert) {
        PinningTrustManager pin = publicCert ? null : new PinningTrustManager(expectedFingerprint);
        try {
            HttpsURLConnection conn = (HttpsURLConnection) URI.create(origin + path).toURL().openConnection();
            if (!publicCert) {
                SSLContext ctx = SSLContext.getInstance("TLS");
                ctx.init(null, new TrustManager[] {pin}, null);
                conn.setSSLSocketFactory(ctx.getSocketFactory());
                conn.setHostnameVerifier((host, session) -> true); // identity is the pinned fingerprint
            }
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setRequestMethod(method);
            conn.setUseCaches(false);
            for (Map.Entry<String, String> h : headers.entrySet()) conn.setRequestProperty(h.getKey(), h.getValue());
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }

            int status = conn.getResponseCode();
            InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Map<String, Object> data = Json.parseObject(text);
            if (status >= 400) {
                throw new ErpException(V.s(data.get("error"), "The server answered " + status + "."));
            }
            Reply reply = new Reply();
            reply.data = data;
            reply.fingerprint = pin == null ? "" : pin.seen;
            return reply;
        } catch (ErpException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new ErpException("The server did not answer. Check the address and that the server is running.");
        } catch (ConnectException | NoRouteToHostException | UnknownHostException e) {
            throw new ErpException("Cannot reach the student server. Check the address, the hotspot and that the server is running.");
        } catch (SSLException e) {
            if (pin != null && pin.mismatch) {
                throw new ErpException("The server certificate has changed. Check it again in Settings and trust it.");
            }
            throw new ErpException(String.valueOf(e.getMessage()));
        } catch (IOException | java.security.GeneralSecurityException e) {
            throw new ErpException(String.valueOf(e.getMessage()), e);
        }
    }

    /** Reads the server's certificate fingerprint so the HOD can confirm it. */
    public Map<String, Object> probe(Object input) {
        String origin = normalizeUrl(input);
        boolean publicCert = isPublicHost(origin);
        Reply reply = request(origin, "/", "GET", new LinkedHashMap<>(), null, null, publicCert);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("url", origin);
        result.put("fingerprint", publicCert ? "" : reply.fingerprint);
        result.put("publicCertificate", publicCert);
        return result;
    }

    /* ------------------------------------ snapshot ---------------------------------- */

    public Map<String, Object> snapshot() {
        List<Map<String, Object>> students = db.query(
                "SELECT st.register_no, st.student_name AS name, st.email,"
                        + " b.name AS batch, sy.year_name AS year, se.section_name AS section"
                        + " FROM students st"
                        + " LEFT JOIN batches b ON b.id = st.batch_id"
                        + " LEFT JOIN study_years sy ON sy.id = st.study_year_id"
                        + " LEFT JOIN sections se ON se.id = st.section_id"
                        + " ORDER BY st.register_no COLLATE NOCASE");

        List<Map<String, Object>> attendance = db.query(
                "SELECT st.register_no, ar.attendance_date AS date, ar.status"
                        + " FROM attendance_records ar JOIN students st ON st.id = ar.student_id");

        List<Map<String, Object>> marks = db.query(
                "SELECT st.register_no, er.exam_type AS exam, er.subject_name AS subject,"
                        + " COALESCE(er.marks_100, er.marks_50) AS mark,"
                        + " CASE WHEN er.marks_100 IS NOT NULL THEN 100 ELSE 50 END AS max_mark"
                        + " FROM exam_records er JOIN students st ON st.id = er.student_id");

        // The ERP tracks Paid or Pending only, so a paid due is sent as fully paid.
        List<Map<String, Object>> dues = db.query(
                "SELECT st.register_no, dr.due_title AS title, dr.amount,"
                        + " CASE WHEN dr.status = 'Paid' THEN dr.amount ELSE 0 END AS paid, dr.status"
                        + " FROM due_records dr JOIN students st ON st.id = dr.student_id");

        // Staff who can sign in to the portal: those with a Staff ID and an email.
        List<Object> staffRows = new ArrayList<>();
        for (Map<String, Object> s : staff.list(new LinkedHashMap<>())) {
            if (V.trim(s.get("staff_id")).isEmpty() || V.trim(s.get("email")).isEmpty()) continue;
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("login_id", V.trim(s.get("staff_id")));
            out.put("name", s.get("staff_name"));
            out.put("email", V.trim(s.get("email")));
            out.put("designation", V.s(s.get("designation")));
            out.put("subjects", s.get("subjects"));
            staffRows.add(out);
        }

        // The weekly timetable, one row per filled period, with the period's times.
        List<Map<String, Object>> timetable = db.query(
                "SELECT b.name AS batch, sy.year_name AS year, se.section_name AS section,"
                        + " te.day_name AS day, te.period_no AS period, te.subject_name AS subject,"
                        + " te.staff_name, te.room_name AS room,"
                        + " COALESCE(tp.start_time, '') AS start_time, COALESCE(tp.end_time, '') AS end_time"
                        + " FROM timetable_entries te"
                        + " JOIN batches b ON b.id = te.batch_id"
                        + " JOIN study_years sy ON sy.id = te.study_year_id"
                        + " JOIN sections se ON se.id = te.section_id"
                        + " LEFT JOIN timetable_periods tp ON tp.batch_id = te.batch_id AND tp.study_year_id = te.study_year_id"
                        + " AND tp.section_id = te.section_id AND tp.period_no = te.period_no"
                        + " WHERE TRIM(te.subject_name) <> ''");

        Map<String, Object> s = settings.get();
        Map<String, Object> st = new LinkedHashMap<>();
        st.put("college_name", V.s(s.get("college_name")));
        st.put("department_name", V.s(s.get("department_name")));
        st.put("department_code", V.s(s.get("department_code")));
        st.put("student_email_domain", V.s(s.get("student_email_domain")));
        st.put("logo_data_url", V.s(s.get("logo_data_url")));
        st.put("background_data_url", V.s(s.get("background_data_url")));

        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("full", true);
        snap.put("students", students);
        snap.put("attendance", attendance);
        snap.put("marks", marks);
        snap.put("dues", dues);
        snap.put("staff", staffRows);
        snap.put("timetable", timetable);
        snap.put("settings", st);
        return snap;
    }

    private Object sendSnapshot(String url, String fingerprint, String key) {
        String body = Json.stringify(snapshot());
        if (body.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new ErpException("The data is too large to send in one go.");
        }
        boolean publicCert = isPublicHost(url);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("x-sync-key", key);
        return request(url, "/api/sync", "POST", headers, body, publicCert ? null : fingerprint, publicCert).data.get("counts");
    }

    /** Downloads the staff changes waiting on the server, applies them, and reports which were applied. */
    private Map<String, Object> pullAndApplyChanges(String url, String fingerprint, String key) {
        boolean publicCert = isPublicHost(url);
        String expected = publicCert ? null : fingerprint;
        Map<String, String> getHeaders = new LinkedHashMap<>();
        getHeaders.put("x-sync-key", key);
        Reply reply = request(url, "/api/queue", "GET", getHeaders, null, expected, publicCert);
        List<Object> items = V.list(reply.data.get("items"));

        Map<String, Object> summary = new LinkedHashMap<>();
        if (items.isEmpty()) {
            summary.put("applied", 0);
            summary.put("failed", 0);
            return summary;
        }
        List<Object> results = queue.apply(items);
        Map<String, Object> ack = new LinkedHashMap<>();
        ack.put("results", results);
        Map<String, String> postHeaders = new LinkedHashMap<>();
        postHeaders.put("Content-Type", "application/json");
        postHeaders.put("x-sync-key", key);
        request(url, "/api/queue/ack", "POST", postHeaders, Json.stringify(ack), expected, publicCert);

        long applied = 0, failed = 0;
        for (Object r : results) {
            if (V.truthy(V.map(r).get("ok"))) applied++;
            else failed++;
        }
        summary.put("applied", applied);
        summary.put("failed", failed);
        return summary;
    }

    private static boolean isSetUp(Map<String, Object> cfg) {
        return V.truthy(cfg.get("url")) && (V.truthy(cfg.get("fingerprint")) || isPublicHost((String) cfg.get("url")));
    }

    public Map<String, Object> syncNow() {
        Map<String, Object> cfg = readConfig();
        String key = readSyncKey(cfg);
        if (!isSetUp(cfg) || key.isEmpty()) throw new ErpException("The student portal is not set up yet.");
        String url = (String) cfg.get("url");
        String fingerprint = V.s(cfg.get("fingerprint"));
        try {
            // Staff changes go into the ERP first, so the snapshot below already includes them.
            Map<String, Object> changes = pullAndApplyChanges(url, fingerprint, key);
            Object counts = sendSnapshot(url, fingerprint, key);
            cfg.put("lastSyncAt", V.now());
            cfg.put("lastError", "");
            writeConfig(cfg);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("counts", counts);
            result.put("changes", changes);
            return result;
        } catch (RuntimeException e) {
            cfg.put("lastError", String.valueOf(e.getMessage()));
            writeConfig(cfg);
            throw e;
        }
    }

    /* ------------------------------ scheduling ------------------------------ */

    /** Called after each save. Several quick saves become one sync. */
    public synchronized void scheduleSync() {
        if (!isSetUp(readConfig())) return;
        if (debounce != null) debounce.cancel(false);
        debounce = scheduler.schedule(this::runQueued, DEBOUNCE_MS, TimeUnit.MILLISECONDS);
    }

    private void runQueued() {
        if (!running.compareAndSet(false, true)) {
            queued = true;
            return;
        }
        try {
            syncNow();
        } catch (RuntimeException e) {
            System.err.println("[portal sync] " + e.getMessage());
        } finally {
            running.set(false);
            if (queued) {
                queued = false;
                scheduleSync();
            }
        }
    }

    /** Checks for staff changes every minute, so they reach the ERP without waiting for a save. */
    public void startAutoSync() {
        scheduler.scheduleWithFixedDelay(this::pollChanges, 60, 60, TimeUnit.SECONDS);
    }

    private void pollChanges() {
        try {
            Map<String, Object> cfg = readConfig();
            String key = readSyncKey(cfg);
            if (!isSetUp(cfg) || key.isEmpty()) return;
            Map<String, Object> changes = pullAndApplyChanges((String) cfg.get("url"), V.s(cfg.get("fingerprint")), key);
            if (V.l(changes.get("applied")) > 0 || V.l(changes.get("failed")) > 0) scheduleSync();
        } catch (RuntimeException e) {
            System.err.println("[portal poll] " + e.getMessage());
        }
    }

    /* ------------------------------ settings ------------------------------ */

    public Map<String, Object> status() {
        Map<String, Object> cfg = readConfig();
        Map<String, Object> st = new LinkedHashMap<>();
        st.put("configured", isSetUp(cfg) && !readSyncKey(cfg).isEmpty());
        st.put("url", V.s(cfg.get("url")));
        st.put("fingerprint", V.s(cfg.get("fingerprint")));
        st.put("hasKey", V.truthy(cfg.get("syncKeyEnc")));
        st.put("lastSyncAt", V.s(cfg.get("lastSyncAt")));
        st.put("lastError", V.s(cfg.get("lastError")));
        return st;
    }

    /**
     * Tests the address, key and confirmed fingerprint with a real sync. Settings are written only if
     * that sync succeeds, so a wrong key or changed certificate is never stored.
     */
    public Map<String, Object> save(Map<String, Object> payload) {
        String origin = normalizeUrl(V.get(payload, "url"));
        String key = V.trim(V.get(payload, "syncKey"));
        String fp = V.trim(V.get(payload, "fingerprint"));
        if (key.length() < 32) throw new ErpException("The sync key must be at least 32 characters. Copy it from the server config.");
        if (!isPublicHost(origin) && !FINGERPRINT.matcher(fp).matches()) {
            throw new ErpException("Check the certificate again before saving.");
        }

        Object counts;
        try {
            counts = sendSnapshot(origin, fp, key);
        } catch (RuntimeException e) {
            Map<String, Object> failure = new LinkedHashMap<>();
            failure.put("success", false);
            failure.put("error", String.valueOf(e.getMessage()));
            failure.put("status", status());
            return failure;
        }
        Map<String, Object> previous = readConfig();
        Map<String, Object> cfg = new LinkedHashMap<>();
        cfg.put("url", origin);
        cfg.put("fingerprint", fp);
        cfg.put("syncKeyEnc", Base64.getEncoder().encodeToString(secrets.encrypt(key)));
        cfg.put("lastSyncAt", V.now());
        cfg.put("lastError", "");
        writeConfig(cfg);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("counts", counts);
        result.put("status", status());
        result.put("previousUrl", V.s(previous.get("url")));
        return result;
    }

    public Map<String, Object> clear() {
        try {
            Files.deleteIfExists(configFile);
        } catch (IOException ignored) {
            // nothing saved
        }
        return StudentService.ok();
    }

    @Override
    public void close() {
        scheduler.shutdownNow();
    }
}
