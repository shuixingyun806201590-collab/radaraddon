package com.yourname.radaraddon.campaign.soldier.client;

/** One continuous exposure per burst. Nearby pulses never alternate black and white frames. */
final class SoldierFlashFade {
    private static final int HOLD = 10;
    private double start, end;
    private float peak;

    boolean expose(double now, float intensity, int duration) {
        float next = intensity * intensity;
        if (peak > 0 && now >= start && now < start + 15) {
            if (next <= peak) return false;
            peak = next;
            start = now;
            end = now + duration;
            return true;
        }
        peak = Math.max(alpha(now), next);
        start = now;
        end = now + duration;
        return true;
    }

    float alpha(double now) {
        if (peak == 0 || now >= end) return 0;
        if (now <= start + HOLD) return peak;
        double t = (now - start - HOLD) / (end - start - HOLD);
        return (float)(peak * (1 - t*t*(3 - 2*t)));
    }
}
