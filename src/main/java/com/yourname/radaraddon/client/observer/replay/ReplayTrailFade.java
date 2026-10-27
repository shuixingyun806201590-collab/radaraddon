package com.yourname.radaraddon.client.observer.replay;

/** Replay-time fading: pausing freezes the evidence; seeking computes its opacity afresh. */
public final class ReplayTrailFade {
    public static final int PROJECTILE_SECONDS = 6;
    public static final long VANISH_GLOW_MILLIS = 800;

    private ReplayTrailFade() {}

    public static int vehicleSeconds(int requested) {
        return requested <= 0 ? 0 : Math.max(5, Math.min(120, requested));
    }

    public static float alpha(ReplayTrailSegment segment, double replayMillis, int vehicleSeconds) {
        if (segment == null) return 0;
        int seconds = segment.projectile() ? PROJECTILE_SECONDS : vehicleSeconds(vehicleSeconds);
        return alpha(replayMillis, segment.timeMillis(), seconds * 1000.0);
    }

    /** Smoothly reaches exactly zero, with no permanent minimum opacity or wall-clock state. */
    public static float alpha(double replayMillis, double sampleMillis, double lifetimeMillis) {
        if (!Double.isFinite(replayMillis) || !Double.isFinite(sampleMillis)
                || !Double.isFinite(lifetimeMillis) || lifetimeMillis <= 0) return 0;
        double age = replayMillis - sampleMillis;
        if (age < 0 || age >= lifetimeMillis) return 0;
        double t = age / lifetimeMillis;
        return (float) (1 - t * t * (3 - 2 * t));
    }

    /** A disappearance is not a hit; this only lets its last marker fade instead of staying forever. */
    public static float headAlpha(double replayMillis, double endMillis) {
        if (!Double.isFinite(replayMillis) || !Double.isFinite(endMillis)) return 0;
        return replayMillis <= endMillis ? 1 : alpha(replayMillis, endMillis, VANISH_GLOW_MILLIS);
    }
}
