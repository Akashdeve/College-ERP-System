package com.cit.erp.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sign-in. Only staff and the HOD use the ERP: a Staff ID plus a 4-digit PIN. A staff record
 * with no PIN yet is set up once: the person confirms their date of birth and creates a PIN.
 * PINs are stored as salted scrypt hashes ("salt:hash"), never as plain text, in the same
 * format the Electron version used, so existing PINs keep working.
 */
public final class AuthService {
    public static final String PIN_SETUP_REQUIRED = "PIN_SETUP_REQUIRED";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final Db db;

    public AuthService(Db db) {
        this.db = db;
    }

    /* ------------------------------- PIN hashing ------------------------------ */

    static boolean isValidPin(Object pin) {
        return V.s(pin).matches("\\d{4}");
    }

    static String hashPin(String pin) {
        byte[] saltBytes = new byte[16];
        RANDOM.nextBytes(saltBytes);
        String salt = hex(saltBytes);
        return salt + ":" + hex(derive(pin, salt));
    }

    static boolean pinMatches(String pin, String stored) {
        String[] parts = V.s(stored).split(":", -1);
        if (parts.length < 2 || parts[0].isEmpty() || parts[1].isEmpty()) return false;
        byte[] expected;
        try {
            expected = unhex(parts[1]);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return MessageDigest.isEqual(expected, derive(pin, parts[0]));
    }

    // The salt is used as text (the hex string itself), exactly as Node's scryptSync(pin, salt, 32) did.
    private static byte[] derive(String pin, String salt) {
        return Scrypt.scrypt(pin.getBytes(StandardCharsets.UTF_8), salt.getBytes(StandardCharsets.UTF_8), 16384, 8, 1, 32);
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] unhex(String s) {
        if (s.length() % 2 != 0) throw new IllegalArgumentException("odd length");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    /* --------------------------------- lockout -------------------------------- */
    // Every 5 wrong PINs locks that account. Each lock lasts twice as long as the one before
    // (1, 2, 4 ... up to 32 minutes). Kept in the database, so restarting does not reset it.

    private void assertNotLocked(String key) {
        Map<String, Object> row = db.one("SELECT fail_count, lock_count, locked_until FROM login_lockouts WHERE lock_key = ?", key);
        if (row != null && ((Number) row.get("locked_until")).longValue() > System.currentTimeMillis()) {
            long seconds = (long) Math.ceil((((Number) row.get("locked_until")).longValue() - System.currentTimeMillis()) / 1000.0);
            throw new ErpException("Too many wrong PINs. Wait " + seconds + " seconds and try again.");
        }
    }

    private void recordFailedAttempt(String key) {
        Map<String, Object> row = db.one("SELECT fail_count, lock_count, locked_until FROM login_lockouts WHERE lock_key = ?", key);
        long fails = (row == null ? 0 : ((Number) row.get("fail_count")).longValue()) + 1;
        long locks = row == null ? 0 : ((Number) row.get("lock_count")).longValue();
        long lockedUntil = 0;
        if (fails >= 5) {
            locks += 1;
            fails = 0;
            lockedUntil = System.currentTimeMillis() + 60_000L * (1L << (Math.min(locks, 6) - 1));
        }
        db.exec("INSERT INTO login_lockouts (lock_key, fail_count, lock_count, locked_until) VALUES (?, ?, ?, ?)"
                + " ON CONFLICT(lock_key) DO UPDATE SET fail_count = excluded.fail_count,"
                + " lock_count = excluded.lock_count, locked_until = excluded.locked_until", key, fails, locks, lockedUntil);
    }

    private void clearLockout(String key) {
        db.exec("DELETE FROM login_lockouts WHERE lock_key = ?", key);
    }

    private Map<String, Object> findStaffForLogin(String identifier) {
        return db.one("SELECT id, staff_id AS identifier, staff_name AS name, designation, dob, pin_hash"
                + " FROM staff WHERE staff_id = ? COLLATE NOCASE AND TRIM(staff_id) <> ''", identifier);
    }

    /* ---------------------------------- sign in -------------------------------- */

    public Map<String, Object> authenticate(Map<String, Object> payload) {
        String role = V.trim(V.get(payload, "role")).toLowerCase();
        String identifier = V.trim(V.get(payload, "identifier"));
        String pin = V.trim(V.get(payload, "pin"));
        String dob = V.trim(V.get(payload, "dob"));
        String newPin = V.trim(V.get(payload, "newPin"));

        if (role.isEmpty() || identifier.isEmpty()) throw new ErpException("Enter your ID to continue");
        // Only staff and HOD can sign in. Students do not use the ERP.
        if (!role.equals("staff") && !role.equals("hod")) throw new ErpException("Unknown login role");

        Map<String, Object> record = findStaffForLogin(identifier);
        if (record == null) throw new ErpException("Invalid Staff ID");

        Object recordId = record.get("id");
        String key = "staff:" + recordId;
        assertNotLocked(key);

        String storedHash = V.s(record.get("pin_hash"));
        if (storedHash.isEmpty()) {
            // First login for this record: confirm the date of birth, then create a PIN.
            // Without a date of birth on record nobody can prove who they are, so the PIN is not
            // set up until the HOD adds it in Staff Details.
            String recordDob = V.s(record.get("dob"));
            if (recordDob.trim().isEmpty()) {
                throw new ErpException("No date of birth is on record for this Staff ID. Ask the HOD to add it in Staff Details.");
            }
            if (dob.isEmpty() || !isValidPin(newPin)) throw new ErpException(PIN_SETUP_REQUIRED);
            if (!recordDob.equals(dob)) {
                recordFailedAttempt(key);
                throw new ErpException("Date of birth does not match our records");
            }
            db.exec("UPDATE staff SET pin_hash = ? WHERE id = ?", hashPin(newPin), recordId);
        } else {
            if (!isValidPin(pin)) throw new ErpException("Enter your 4-digit PIN");
            if (!pinMatches(pin, storedHash)) {
                recordFailedAttempt(key);
                throw new ErpException("Wrong PIN");
            }
        }

        clearLockout(key);

        String designation = V.s(record.get("designation")).trim().toLowerCase();
        boolean isHod = designation.equals("hod") || designation.equals("head of department");
        if (role.equals("hod") && !isHod) throw new ErpException("This Staff ID is not registered as HOD");

        Map<String, Object> user = new LinkedHashMap<>();
        user.put("role", isHod ? "hod" : "staff");
        user.put("id", recordId);
        user.put("identifier", record.get("identifier"));
        user.put("name", record.get("name"));
        user.put("designation", record.get("designation"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("user", user);
        return result;
    }

    /**
     * Confirms the signed-in staff member's PIN before a delete. Uses the same lockout as
     * sign-in, so guessing PINs here is blocked too.
     */
    public Map<String, Object> verifyStaffPin(Map<String, Object> payload) {
        String identifier = V.trim(V.get(payload, "identifier"));
        String pin = V.trim(V.get(payload, "pin"));
        Map<String, Object> record = findStaffForLogin(identifier);
        if (record == null || V.s(record.get("pin_hash")).isEmpty()) throw new ErpException("Your PIN is not set up");

        String key = "staff:" + record.get("id");
        assertNotLocked(key);

        if (!isValidPin(pin)) throw new ErpException("Enter your 4-digit PIN");
        if (!pinMatches(pin, V.s(record.get("pin_hash")))) {
            recordFailedAttempt(key);
            throw new ErpException("Wrong PIN");
        }
        clearLockout(key);
        return StudentService.ok();
    }

    /** Admin: clears a PIN so the person sets a new one at their next login. */
    public Map<String, Object> resetLoginPin(Map<String, Object> payload) {
        String role = V.trim(V.get(payload, "role")).toLowerCase();
        Object id = V.n(V.get(payload, "id"));
        if (role.equals("student")) {
            db.exec("UPDATE students SET pin_hash = ? WHERE id = ?", "", id);
        } else if (role.equals("staff") || role.equals("hod")) {
            db.exec("UPDATE staff SET pin_hash = ? WHERE id = ?", "", id);
            clearLockout("staff:" + V.l(id)); // a reset also clears any lockout
        } else {
            throw new ErpException("Unknown login role");
        }
        return StudentService.ok();
    }
}
