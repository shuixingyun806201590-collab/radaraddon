package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.radar.AirborneTrackQuality;

/** Pure presentation rules for measured radar contacts; never resolves a world entity. */
public final class AirborneContactStyle {
    public static final int LIVE = 0;
    public static final int WEAK = 1;
    public static final int COAST = 2;
    public static final int FROZEN = 3;
    public static final double MAX_FRAME_EXTRAP_SECONDS = 0.35;

    private AirborneContactStyle() {}

    public static float quality(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
    }

    public static double ageTicks(int observationAge, long elapsedMillis) {
        return Math.max(0, observationAge) + Math.max(0L, elapsedMillis) / 50.0;
    }

    public static boolean degraded(int state, float quality, boolean jammed) {
        return state != LIVE || quality(quality) < AirborneTrackQuality.RELIABLE_MIN || jammed;
    }

    /** Position is already estimated at packet time: only add a bounded inter-packet interval. */
    public static double extrapolationSeconds(int state, int observationAge, long elapsedMillis) {
        if (state >= FROZEN || state < LIVE) return 0.0;
        double seconds = Math.min(MAX_FRAME_EXTRAP_SECONDS, Math.max(0L, elapsedMillis) / 1000.0);
        double age = Math.max(0, observationAge);
        return Math.max(0.0, AirborneTrackQuality.coastSeconds(age + seconds * 20.0)
                - AirborneTrackQuality.coastSeconds(age));
    }

    /** Degraded contacts blink without snapping off; all stale contacts eventually fade to zero. */
    public static float opacity(long id, int state, float quality, boolean jammed, int observationAge,
                                long elapsedMillis, long nowMillis, int fadeStartTicks, int memoryTicks) {
        double age = ageTicks(observationAge, elapsedMillis);
        if (memoryTicks <= 0 || age >= memoryTicks) return 0f;
        double fadeStart = Math.min(Math.max(0, fadeStartTicks), memoryTicks - 1);
        double fade = age <= fadeStart ? 1.0 : (memoryTicks - age) / (memoryTicks - fadeStart);
        float q = quality(quality);
        double strength = 0.45 + 0.55 * q;
        if (degraded(state, q, jammed)) {
            long phase = Math.floorMod(nowMillis / 230L + Math.floorMod(id, 7L), 4L);
            strength *= phase < 2 ? 1.0 : 0.3;
            if (state >= FROZEN) strength *= 0.7;
        }
        return (float) Math.max(0.0, Math.min(1.0, strength * fade));
    }

    public static String label(int state, float quality, boolean jammed) {
        if (state >= FROZEN || state < LIVE) return "LOST";
        if (state == COAST) return jammed ? "JAM COAST" : "COAST";
        if (jammed) return "JAM";
        return state == WEAK || quality(quality) < AirborneTrackQuality.RELIABLE_MIN ? "WEAK" : "";
    }

    public static boolean selectable(int state, float quality, double ageTicks, int memoryTicks) {
        return state >= LIVE && state < FROZEN && quality(quality) > 0f && ageTicks < memoryTicks;
    }

    public static float relativeAz(float worldAz, float centerAz) {
        float angle = (worldAz - centerAz) % 360f;
        if (angle >= 180f) angle -= 360f;
        if (angle < -180f) angle += 360f;
        return angle;
    }

    public static double displayRange(double chosen, boolean stt, boolean hasLock, double lockDistance) {
        double base = Double.isFinite(chosen) && chosen > 1 ? chosen : 8000.0;
        if (stt && hasLock && Double.isFinite(lockDistance) && lockDistance > 0)
            return Math.max(500.0, Math.min(base, lockDistance * 2.0));
        return base;
    }

    /** A profile's last allowed volume cycles to minimum instead of getting stuck at its clamp. */
    public static float cycleWithinProfile(float current, float nextStep, float minimum, float maximum) {
        return current >= maximum - 0.01f ? minimum : Math.min(maximum, nextStep);
    }
}
