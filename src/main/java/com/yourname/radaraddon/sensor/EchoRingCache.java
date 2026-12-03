package com.yourname.radaraddon.sensor;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 已算好的回波圈。搜索只按方位取数，不在这里打射线。
 */
public final class EchoRingCache {
    private static final ConcurrentHashMap<Long, EchoRing> RINGS = new ConcurrentHashMap<>();

    private EchoRingCache() {}

    public static boolean has(long shipId) {
        EchoRing ring = RINGS.get(shipId);
        return ring != null && ring.complete;
    }

    public static EchoRing get(long shipId) {
        return RINGS.get(shipId);
    }

    public static void put(long shipId, EchoRing ring) {
        if (shipId == 0L || ring == null) return;
        RINGS.put(shipId, ring);
    }

    public static void clear(long shipId) {
        RINGS.remove(shipId);
    }

    /**
     * @return 该方向的 sigma；没有圈时 -1，搜索改走原来的面
     */
    public static float sigma(long shipId, double sx, double sy, double sz,
                              double rx, double ry, double rz,
                              float bowX, float bowZ, float upX, float upY, float upZ,
                              double lambda) {
        return sample(shipId, sx, sy, sz, rx, ry, rz, bowX, bowZ, upX, upY, upZ, lambda, false);
    }

    /** Unified receiver: every complete structural ring counts, including ordinary uncoated ships. */
    public static float sigmaAny(long shipId, double sx, double sy, double sz,
                                 double rx, double ry, double rz,
                                 float bowX, float bowZ, float upX, float upY, float upZ,
                                 double lambda) {
        return sample(shipId, sx, sy, sz, rx, ry, rz, bowX, bowZ, upX, upY, upZ, lambda, true);
    }

    private static float sample(long shipId, double sx, double sy, double sz,
                                double rx, double ry, double rz,
                                float bowX, float bowZ, float upX, float upY, float upZ,
                                double lambda, boolean allStructures) {
        EchoRing ring = RINGS.get(shipId);
        if (ring == null || !ring.complete || (!allStructures && !ring.radar)) return -1f;
        double tx = rx - sx, ty = ry - sy, tz = rz - sz;
        double len = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (len < 1.0) return -1f;
        int band = bandOf(lambda);
        double elev = Math.toDegrees(Math.asin(clamp((tx * upX + ty * upY + tz * upZ) / len, -1, 1)));
        if (Math.abs(elev) > 20.0) {
            return ring.plan[band];
        }
        double bow = Math.atan2(bowZ, bowX);
        double aim = Math.atan2(tz, tx);
        double rel = Math.toDegrees(aim - bow);
        while (rel > 180) rel -= 360;
        while (rel < -180) rel += 360;
        int bin = Math.floorMod((int) Math.round(rel / 10.0), EchoRing.AZ);
        return ring.az[band * EchoRing.AZ + bin];
    }

    public static int bandOf(double lambda) {
        double lam = lambda > 1e-4 ? lambda : 0.10;
        double ghz = 0.299792 / lam;
        if (ghz < 2.0) return 0;
        if (ghz < 4.0) return 1;
        if (ghz < 8.0) return 2;
        if (ghz < 12.0) return 3;
        return 4;
    }

    /** 显示用：回波越小，字节越小，线越贴着机体。 */
    public static byte gloss(float sigma) {
        double db = 10.0 * Math.log10(Math.max(sigma, 1.0e-4));
        int v = (int) Math.round((db + 40.0) / 60.0 * 255.0);
        if (v < 0) v = 0;
        if (v > 255) v = 255;
        return (byte) v;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
