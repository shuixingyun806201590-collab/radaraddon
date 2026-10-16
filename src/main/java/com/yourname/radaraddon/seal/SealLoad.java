package com.yourname.radaraddon.seal;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Opens sealed kernel bytes. Top-level, no Minecraft types. Key parts via reflection. */
public final class SealLoad {

    private SealLoad() {}

    public static byte[] open(String resource) {
        byte[] key = material();
        try (InputStream in = SealLoad.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException(resource);
            }
            byte[] all = in.readAllBytes();
            if (all.length < 32 || all[0] != 'R' || all[1] != 'K' || all[2] != 'S' || all[3] != 'L') {
                throw new IllegalStateException("short");
            }
            byte[] nonce = new byte[12];
            System.arraycopy(all, 4, nonce, 0, 12);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
            return cipher.doFinal(all, 16, all.length - 16);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    /** SHA-256 of the assembled key, first 8 hex chars. Does not keep a static key field. */
    public static String fingerprint() {
        byte[] key = material();
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(key);
            return String.format("%02x%02x%02x%02x", d[0] & 0xff, d[1] & 0xff, d[2] & 0xff, d[3] & 0xff);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        } finally {
            Arrays.fill(key, (byte) 0);
        }
    }

    private static byte[] material() {
        try {
            Class<?> parts = Class.forName("com.yourname.radaraddon.seal.SealKeyParts");
            if (!parts.getField("PRESENT").getBoolean(null)) {
                throw new IllegalStateException("sealed kernel needs a key build");
            }
            byte[] out = new byte[32];
            for (int i = 0; i < 4; i++) {
                byte[] a = (byte[]) parts.getField("A" + i).get(null);
                byte[] m = (byte[]) parts.getField("M" + i).get(null);
                if (a == null || m == null || a.length != 8 || m.length != 8) {
                    throw new IllegalStateException("sealed kernel needs a key build");
                }
                for (int j = 0; j < 8; j++) {
                    out[i * 8 + j] = (byte) (a[j] ^ m[j]);
                }
            }
            return out;
        } catch (IllegalStateException ex) {
            throw ex;
        } catch (ClassNotFoundException | NoSuchFieldException | IllegalAccessException ex) {
            throw new IllegalStateException("sealed kernel needs a key build");
        }
    }

    public static RuntimeException raise(Throwable t) {
        if (t instanceof RuntimeException re) {
            return re;
        }
        if (t instanceof Error err) {
            throw err;
        }
        return new IllegalStateException(t);
    }
}
