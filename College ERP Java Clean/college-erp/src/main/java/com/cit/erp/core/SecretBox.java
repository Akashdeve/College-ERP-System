package com.cit.erp.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypts small secrets stored on disk (the Google refresh token, the portal sync key) with AES-256-GCM.
 *
 * The Electron version used the operating system's secure storage. A plain Java server has no
 * equivalent, so the key comes from the ERP_SECRET_KEY environment variable when it is set
 * (best: the key is then not on disk at all), otherwise from a key file next to the database,
 * created on first use and readable only by the current user.
 */
public final class SecretBox {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final byte[] key;

    public SecretBox(Path dataDir, String envKey) {
        try {
            if (envKey != null && !envKey.isBlank()) {
                // Any text works as the key: it is stretched to 32 bytes with SHA-256.
                key = java.security.MessageDigest.getInstance("SHA-256").digest(envKey.getBytes(StandardCharsets.UTF_8));
            } else {
                Path file = dataDir.resolve("secret.key");
                if (Files.exists(file)) {
                    key = Base64.getDecoder().decode(Files.readString(file).trim());
                } else {
                    byte[] fresh = new byte[32];
                    RANDOM.nextBytes(fresh);
                    Files.createDirectories(dataDir);
                    Files.writeString(file, Base64.getEncoder().encodeToString(fresh));
                    try {
                        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
                    } catch (UnsupportedOperationException ignored) {
                        // Windows: the file inherits the folder's permissions.
                    }
                    key = fresh;
                }
            }
        } catch (IOException | GeneralSecurityException e) {
            throw new ErpException("Could not set up secure storage: " + e.getMessage(), e);
        }
    }

    public byte[] encrypt(String plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] body = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = Arrays.copyOf(iv, iv.length + body.length);
            System.arraycopy(body, 0, out, iv.length, body.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new ErpException("Could not encrypt: " + e.getMessage(), e);
        }
    }

    /** Returns null when the data cannot be decrypted (wrong key, damaged file). */
    public String decrypt(byte[] data) {
        try {
            if (data.length < 13) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, data, 0, 12));
            return new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }
}
