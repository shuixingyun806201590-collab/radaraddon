package com.yourname.radaraddon.campaign.soldier.client;

/** One continuous exposure per burst. Nearby pulses never alternate black and white frames. */
final class SoldierFlashFade {
    private static final double TAIL = Math.exp(-5.5);
    private double start, end;
    private float peak;

    boolean expose(double now, float intensity, int duration) {
        float next = intensity * intensity;
        if (peak > 0 && now >= start && now < start + 15) {
            peak = Math.max(peak, next);
            return false;
        }
        peak = Math.max(alpha(now), next);
        start = now;
        end = now + duration;
        return true;
    }

    float alpha(double now) {
        if (peak == 0 || now >= end) return 0;
        double t = Math.max(0, (now - start) / (end - start));
        return (float)(peak * (Math.exp(-5.5 * t) - TAIL) / (1 - TAIL));
    }
}
