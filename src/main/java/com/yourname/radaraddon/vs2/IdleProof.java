package com.yourname.radaraddon.vs2;

/** A speed snapshot alone cannot distinguish a parked hull from a turning point or slow drift. */
record IdleProof(long since, long last, double x, double y, double z) {
    static boolean stationary(double speedSq, double omegaSq) {
        return speedSq >= 0 && speedSq < 0.05 * 0.05 && omegaSq >= 0 && omegaSq < 0.005 * 0.005;
    }

    static IdleProof sample(IdleProof old, long tick, double x, double y, double z) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
        if (old != null && tick >= old.last && tick - old.last <= 20) {
            double dx = x - old.x, dy = y - old.y, dz = z - old.z;
            if (dx*dx + dy*dy + dz*dz <= 0.25 * 0.25)
                return new IdleProof(old.since, tick, old.x, old.y, old.z);
        }
        return new IdleProof(tick, tick, x, y, z);
    }

    boolean ready(long tick, long required) {
        return tick >= last && tick - last <= 20 && tick - since >= Math.max(200L, required);
    }
}
