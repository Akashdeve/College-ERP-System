package com.cit.erp.core;

import java.security.GeneralSecurityException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * scrypt (RFC 7914), written with only the JDK. The ERP stores login PINs as
 * {@code salt:hash} using scrypt with N=16384, r=8, p=1 (what Node's scryptSync used),
 * so existing PIN hashes in the database keep working after the move to Java.
 */
public final class Scrypt {
    private Scrypt() {}

    public static byte[] scrypt(byte[] password, byte[] salt, int n, int r, int p, int dkLen) {
        if (n < 2 || (n & (n - 1)) != 0) throw new IllegalArgumentException("N must be a power of 2");
        try {
            byte[] b = pbkdf2Sha256(password, salt, p * 128 * r);
            int[] xy = new int[64 * r];
            int[] v = new int[32 * n * r];
            for (int i = 0; i < p; i++) smix(b, i * 128 * r, r, n, v, xy);
            return pbkdf2Sha256(password, b, dkLen);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** PBKDF2-HMAC-SHA256 with a single iteration, as scrypt uses it. */
    private static byte[] pbkdf2Sha256(byte[] password, byte[] salt, int dkLen) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(password.length == 0 ? new byte[1] : password, "HmacSHA256"));
        // An empty password is a valid HMAC key (same as a key of zero bytes); one zero byte pads to the same key.
        byte[] out = new byte[dkLen];
        int produced = 0;
        int block = 1;
        while (produced < dkLen) {
            mac.update(salt);
            mac.update(new byte[] {(byte) (block >>> 24), (byte) (block >>> 16), (byte) (block >>> 8), (byte) block});
            byte[] t = mac.doFinal();
            int len = Math.min(t.length, dkLen - produced);
            System.arraycopy(t, 0, out, produced, len);
            produced += len;
            block++;
        }
        return out;
    }

    private static void smix(byte[] b, int bi, int r, int n, int[] v, int[] xy) {
        int words = 32 * r;
        int[] x = new int[words];
        int[] y = new int[words];
        for (int k = 0; k < words; k++) {
            int o = bi + k * 4;
            x[k] = (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | ((b[o + 3] & 0xff) << 24);
        }
        for (int i = 0; i < n; i++) {
            System.arraycopy(x, 0, v, i * words, words);
            blockMix(x, y, r);
        }
        for (int i = 0; i < n; i++) {
            int j = x[(2 * r - 1) * 16] & (n - 1);
            int base = j * words;
            for (int k = 0; k < words; k++) x[k] ^= v[base + k];
            blockMix(x, y, r);
        }
        for (int k = 0; k < words; k++) {
            int o = bi + k * 4;
            b[o] = (byte) x[k];
            b[o + 1] = (byte) (x[k] >>> 8);
            b[o + 2] = (byte) (x[k] >>> 16);
            b[o + 3] = (byte) (x[k] >>> 24);
        }
    }

    /** BlockMix: x is replaced by the mixed block (y is scratch space). */
    private static void blockMix(int[] x, int[] y, int r) {
        int[] t = new int[16];
        System.arraycopy(x, (2 * r - 1) * 16, t, 0, 16);
        for (int i = 0; i < 2 * r; i++) {
            for (int k = 0; k < 16; k++) t[k] ^= x[i * 16 + k];
            salsa208(t);
            // even blocks go to the first half, odd blocks to the second half
            int dest = (i % 2 == 0) ? (i / 2) * 16 : (r + i / 2) * 16;
            System.arraycopy(t, 0, y, dest, 16);
        }
        System.arraycopy(y, 0, x, 0, 32 * r);
    }

    private static void salsa208(int[] b) {
        int[] x = b.clone();
        for (int i = 0; i < 8; i += 2) {
            x[4] ^= Integer.rotateLeft(x[0] + x[12], 7);
            x[8] ^= Integer.rotateLeft(x[4] + x[0], 9);
            x[12] ^= Integer.rotateLeft(x[8] + x[4], 13);
            x[0] ^= Integer.rotateLeft(x[12] + x[8], 18);
            x[9] ^= Integer.rotateLeft(x[5] + x[1], 7);
            x[13] ^= Integer.rotateLeft(x[9] + x[5], 9);
            x[1] ^= Integer.rotateLeft(x[13] + x[9], 13);
            x[5] ^= Integer.rotateLeft(x[1] + x[13], 18);
            x[14] ^= Integer.rotateLeft(x[10] + x[6], 7);
            x[2] ^= Integer.rotateLeft(x[14] + x[10], 9);
            x[6] ^= Integer.rotateLeft(x[2] + x[14], 13);
            x[10] ^= Integer.rotateLeft(x[6] + x[2], 18);
            x[3] ^= Integer.rotateLeft(x[15] + x[11], 7);
            x[7] ^= Integer.rotateLeft(x[3] + x[15], 9);
            x[11] ^= Integer.rotateLeft(x[7] + x[3], 13);
            x[15] ^= Integer.rotateLeft(x[11] + x[7], 18);
            x[1] ^= Integer.rotateLeft(x[0] + x[3], 7);
            x[2] ^= Integer.rotateLeft(x[1] + x[0], 9);
            x[3] ^= Integer.rotateLeft(x[2] + x[1], 13);
            x[0] ^= Integer.rotateLeft(x[3] + x[2], 18);
            x[6] ^= Integer.rotateLeft(x[5] + x[4], 7);
            x[7] ^= Integer.rotateLeft(x[6] + x[5], 9);
            x[4] ^= Integer.rotateLeft(x[7] + x[6], 13);
            x[5] ^= Integer.rotateLeft(x[4] + x[7], 18);
            x[11] ^= Integer.rotateLeft(x[10] + x[9], 7);
            x[8] ^= Integer.rotateLeft(x[11] + x[10], 9);
            x[9] ^= Integer.rotateLeft(x[8] + x[11], 13);
            x[10] ^= Integer.rotateLeft(x[9] + x[8], 18);
            x[12] ^= Integer.rotateLeft(x[15] + x[14], 7);
            x[13] ^= Integer.rotateLeft(x[12] + x[15], 9);
            x[14] ^= Integer.rotateLeft(x[13] + x[12], 13);
            x[15] ^= Integer.rotateLeft(x[14] + x[13], 18);
        }
        for (int i = 0; i < 16; i++) b[i] += x[i];
    }
}
