package com.cit.erp.core;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Google sign-in and Google Forms API calls.
 *
 * Installed-app flow: the person's browser opens Google's sign-in page, Google redirects to a
 * short-lived server on 127.0.0.1 (a random free port), and the refresh token is stored encrypted
 * in the data folder. Tokens never reach the browser page.
 */
public final class GoogleClient {
    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String FORMS_API = "https://forms.googleapis.com/v1/forms";
    private static final String SCOPES = "https://www.googleapis.com/auth/forms.body "
            + "https://www.googleapis.com/auth/forms.responses.readonly";
    private static final long SIGN_IN_TIMEOUT_SECONDS = 120;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final String clientId;
    private final String clientSecret;
    private final Path tokenFile;
    private final SecretBox secrets;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private final ScheduledExecutorService timers = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "google-signin-timer");
        t.setDaemon(true);
        return t;
    });

    private Pending pending;

    private static final class Pending {
        HttpServer server;
        CompletableFuture<String> code = new CompletableFuture<>();
        String verifier;
        String redirectUri;
        java.util.concurrent.ScheduledFuture<?> timeout;
    }

    public GoogleClient(String clientId, String clientSecret, Path dataDir, SecretBox secrets) {
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
        this.tokenFile = dataDir.resolve("google-tokens.bin");
        this.secrets = secrets;
    }

    public boolean isConfigured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty() && !clientId.startsWith("PASTE_");
    }

    /* ----------------------------- token storage ----------------------------- */

    private Map<String, Object> readTokens() {
        try {
            if (!Files.exists(tokenFile)) return null;
            String plain = secrets.decrypt(Files.readAllBytes(tokenFile));
            return plain == null ? null : Json.parseObject(plain);
        } catch (IOException e) {
            return null;
        }
    }

    private void writeTokens(String refreshToken, String accessToken, Object expiresIn) {
        Map<String, Object> tokens = new LinkedHashMap<>();
        tokens.put("client_id", clientId);
        tokens.put("refresh_token", refreshToken);
        tokens.put("access_token", accessToken);
        tokens.put("expires_at", System.currentTimeMillis() + (V.l(expiresIn) - 60) * 1000);
        try {
            Files.write(tokenFile, secrets.encrypt(Json.stringify(tokens)));
        } catch (IOException e) {
            throw new ErpException("Could not save the Google sign-in: " + e.getMessage(), e);
        }
    }

    public boolean isConnected() {
        Map<String, Object> tokens = readTokens();
        return tokens != null && V.truthy(tokens.get("refresh_token")) && clientId.equals(tokens.get("client_id"));
    }

    public synchronized Map<String, Object> disconnect() {
        cancelConnect();
        try {
            Files.deleteIfExists(tokenFile);
        } catch (IOException ignored) {
            // Already disconnected.
        }
        return ok();
    }

    /* ------------------------------- sign-in flow ------------------------------ */

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    /** Stops a sign-in that is still waiting. */
    public synchronized Map<String, Object> cancelConnect() {
        if (pending != null) {
            Pending p = pending;
            pending = null;
            p.code.completeExceptionally(new ErpException("Google sign-in was cancelled."));
            shutdown(p);
        }
        return ok();
    }

    private void shutdown(Pending p) {
        if (p.timeout != null) p.timeout.cancel(false);
        if (p.server != null) p.server.stop(0);
    }

    /**
     * Step 1: starts the one-off local server and returns the Google page the person must open.
     * Step 2 ({@link #awaitConnect()}) waits for them to finish there.
     */
    public synchronized String startConnect() {
        if (!isConfigured()) {
            throw new ErpException("Google is not set up yet. Add the client ID and secret in config/application.properties, then restart the ERP.");
        }
        cancelConnect(); // a new click replaces any sign-in that is still waiting

        byte[] verifierBytes = new byte[32];
        RANDOM.nextBytes(verifierBytes);
        String verifier = base64Url(verifierBytes);
        String challenge;
        try {
            challenge = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        byte[] stateBytes = new byte[16];
        RANDOM.nextBytes(stateBytes);
        String state = base64Url(stateBytes);

        Pending p = new Pending();
        p.verifier = verifier;
        try {
            p.server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        } catch (IOException e) {
            throw new ErpException("Could not start the Google sign-in helper: " + e.getMessage(), e);
        }
        p.redirectUri = "http://127.0.0.1:" + p.server.getAddress().getPort() + "/callback";
        p.server.createContext("/callback", exchange -> {
            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
            byte[] body = "<p style=\"font-family:sans-serif\">Google sign-in finished. You can close this tab and return to the ERP.</p>"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();

            if (query.containsKey("error")) {
                p.code.completeExceptionally(new ErpException("Google sign-in was cancelled."));
            } else if (!V.truthy(query.get("code")) || !state.equals(query.get("state"))) {
                p.code.completeExceptionally(new ErpException("Google sign-in could not be verified. Try again."));
            } else {
                p.code.complete(query.get("code"));
            }
        });
        p.server.start();
        p.timeout = timers.schedule(() -> p.code.completeExceptionally(
                new ErpException("Google sign-in timed out. Click Connect Google to try again.")),
                SIGN_IN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        pending = p;

        return AUTH_URL + "?" + "client_id=" + enc(clientId)
                + "&redirect_uri=" + enc(p.redirectUri)
                + "&response_type=code"
                + "&scope=" + enc(SCOPES)
                + "&code_challenge=" + enc(challenge)
                + "&code_challenge_method=S256"
                + "&access_type=offline"
                + "&prompt=consent"
                + "&state=" + enc(state);
    }

    /** Step 2: blocks until the person finishes signing in (or it times out or is cancelled). */
    public Map<String, Object> awaitConnect() {
        Pending p;
        synchronized (this) {
            p = pending;
        }
        if (p == null) throw new ErpException("Google sign-in was cancelled.");

        try {
            String code;
            try {
                code = p.code.get(SIGN_IN_TIMEOUT_SECONDS + 10, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException e) {
                throw e.getCause() instanceof ErpException ? (ErpException) e.getCause() : new ErpException(e.getCause().getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ErpException("Google sign-in was interrupted.");
            } catch (TimeoutException e) {
                throw new ErpException("Google sign-in timed out. Click Connect Google to try again.");
            }

            Map<String, String> form = new LinkedHashMap<>();
            form.put("grant_type", "authorization_code");
            form.put("code", code);
            form.put("redirect_uri", p.redirectUri);
            form.put("code_verifier", p.verifier);
            Map<String, Object> data = postToken(form);

            if (!V.truthy(data.get("refresh_token"))) {
                throw new ErpException("Google did not return a refresh token. Click Connect Google again.");
            }
            writeTokens((String) data.get("refresh_token"), (String) data.get("access_token"), data.get("expires_in"));
            return ok();
        } finally {
            synchronized (this) {
                if (pending == p) pending = null;
            }
            shutdown(p);
        }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) return out;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            String k = URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq), StandardCharsets.UTF_8);
            String v = eq < 0 ? "" : URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            out.put(k, v);
        }
        return out;
    }

    /** Error that carries Google's error code (for example invalid_grant). */
    private static final class TokenError extends ErpException {
        private static final long serialVersionUID = 1L;
        final String code;

        TokenError(String message, String code) {
            super(message);
            this.code = code;
        }
    }

    private Map<String, Object> postToken(Map<String, String> params) {
        Map<String, String> all = new LinkedHashMap<>();
        all.put("client_id", clientId);
        all.put("client_secret", clientSecret);
        all.putAll(params);
        StringBuilder body = new StringBuilder();
        for (Map.Entry<String, String> e : all.entrySet()) {
            if (body.length() > 0) body.append('&');
            body.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        HttpRequest request = HttpRequest.newBuilder(URI.create(TOKEN_URL))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        HttpResponse<String> response = send(request);
        Map<String, Object> data = Json.parseObject(response.body());
        if (response.statusCode() / 100 != 2) {
            String message = V.s(data.get("error_description"), V.s(data.get("error"), "Google token request failed"));
            throw new TokenError(message, V.s(data.get("error")));
        }
        return data;
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new ErpException("Could not reach Google: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ErpException("The request to Google was interrupted.");
        }
    }

    private String accessToken() {
        Map<String, Object> tokens = readTokens();
        if (tokens == null || !V.truthy(tokens.get("refresh_token"))) {
            throw new ErpException("Google is not connected. Click Connect Google first.");
        }
        if (!clientId.equals(tokens.get("client_id"))) {
            disconnect();
            throw new ErpException("The Google client was changed. Click Connect Google again.");
        }
        if (V.truthy(tokens.get("access_token")) && V.l(tokens.get("expires_at")) > System.currentTimeMillis()) {
            return (String) tokens.get("access_token");
        }

        try {
            Map<String, String> form = new LinkedHashMap<>();
            form.put("grant_type", "refresh_token");
            form.put("refresh_token", (String) tokens.get("refresh_token"));
            Map<String, Object> data = postToken(form);
            writeTokens((String) tokens.get("refresh_token"), (String) data.get("access_token"), data.get("expires_in"));
            return (String) data.get("access_token");
        } catch (TokenError e) {
            if ("invalid_grant".equals(e.code)) {
                disconnect();
                throw new ErpException("Google sign-in expired. Click Connect Google again.");
            }
            if ("invalid_client".equals(e.code)) {
                disconnect();
                throw new ErpException("Google does not accept the Client ID or Secret in config/application.properties. "
                        + "Fix them, restart the ERP, then click Connect Google.");
            }
            throw e;
        }
    }

    /* ------------------------------- Forms API --------------------------------- */

    private Map<String, Object> api(String method, String url, Object body) {
        String token = accessToken();
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + token);
        if (body != null) {
            builder.header("Content-Type", "application/json");
            builder.method(method, HttpRequest.BodyPublishers.ofString(Json.stringify(body)));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        HttpResponse<String> response = send(builder.build());
        Map<String, Object> data = Json.parseObject(response.body());
        if (response.statusCode() / 100 != 2) {
            String message = V.s(V.map(data.get("error")).get("message"));
            throw new ErpException(message.isEmpty() ? "Google request failed (" + response.statusCode() + ")" : message);
        }
        return data;
    }

    private static Map<String, Object> buildItem(Map<String, Object> question) {
        String type = V.s(question.get("type"));
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("required", V.truthy(question.get("required")));

        switch (type) {
            case "short_text":
                q.put("textQuestion", mapOf("paragraph", false));
                break;
            case "paragraph":
                q.put("textQuestion", mapOf("paragraph", true));
                break;
            case "multiple_choice":
            case "checkbox":
            case "dropdown": {
                String googleType = type.equals("multiple_choice") ? "RADIO" : type.equals("checkbox") ? "CHECKBOX" : "DROP_DOWN";
                List<Object> options = new ArrayList<>();
                for (Object o : V.list(question.get("options"))) options.add(mapOf("value", o));
                Map<String, Object> choice = new LinkedHashMap<>();
                choice.put("type", googleType);
                choice.put("options", options);
                q.put("choiceQuestion", choice);
                break;
            }
            case "date": {
                Map<String, Object> date = new LinkedHashMap<>();
                date.put("includeTime", false);
                date.put("includeYear", true);
                q.put("dateQuestion", date);
                break;
            }
            default:
                throw new ErpException("Unsupported question type: " + type);
        }

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("title", question.get("label"));
        item.put("questionItem", mapOf("question", q));
        return item;
    }

    private static Map<String, Object> mapOf(String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(key, value);
        return m;
    }

    /** Creates the form, adds the questions, and returns the ids Google assigned. */
    public Map<String, Object> createForm(String title, List<Map<String, Object>> questions) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("title", title);
        info.put("documentTitle", title);
        Map<String, Object> created = api("POST", FORMS_API, mapOf("info", info));
        String formId = (String) created.get("formId");

        if (!questions.isEmpty()) {
            List<Object> requests = new ArrayList<>();
            for (int i = 0; i < questions.size(); i++) {
                Map<String, Object> create = new LinkedHashMap<>();
                create.put("item", buildItem(questions.get(i)));
                create.put("location", mapOf("index", i));
                requests.add(mapOf("createItem", create));
            }
            api("POST", FORMS_API + "/" + formId + ":batchUpdate", mapOf("requests", requests));
        }

        Map<String, Object> full = api("GET", FORMS_API + "/" + formId, null);
        List<Object> questionIds = new ArrayList<>();
        for (Object item : V.list(full.get("items"))) {
            Map<String, Object> question = V.map(V.map(V.map(item).get("questionItem")).get("question"));
            questionIds.add(V.s(question.get("questionId")));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("formId", formId);
        result.put("responderUri", V.s(created.get("responderUri"), V.s(full.get("responderUri"))));
        result.put("questionIds", questionIds);
        return result;
    }

    /** Reads an existing form (any form the connected account can open). */
    public Map<String, Object> getForm(String formId) {
        return api("GET", FORMS_API + "/" + formId, null);
    }

    public List<Object> listResponses(String formId) {
        List<Object> all = new ArrayList<>();
        String pageToken = "";
        do {
            String suffix = pageToken.isEmpty() ? "" : "?pageToken=" + enc(pageToken);
            Map<String, Object> page = api("GET", FORMS_API + "/" + formId + "/responses" + suffix, null);
            all.addAll(V.list(page.get("responses")));
            pageToken = V.s(page.get("nextPageToken"));
        } while (!pageToken.isEmpty());
        return all;
    }

    private static Map<String, Object> ok() {
        return mapOf("success", true);
    }
}
