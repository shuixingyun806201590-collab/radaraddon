package com.yourname.radaraddon.seal;

import java.io.InputStream;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Opens sealed kernel bytes. Top-level, no Minecraft types. */
public final class SealLoad {
    static final byte[] KEY = {
            19, 83, 44, 7, (byte) 210, 16, 91, (byte) 128,
            33, (byte) 240, 12, 77, 5, (byte) 199, 61, 14,
            88, 3, (byte) 156, 42, 11, (byte) 230, 70, 9,
            (byte) 174, 27, 6, (byte) 201, 53, 18, 99, 4
    };

    private SealLoad() {}

    public static byte[] open(String resource) {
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
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY, "AES"), new GCMParameterSpec(128, nonce));
            return cipher.doFinal(all, 16, all.length - 16);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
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
