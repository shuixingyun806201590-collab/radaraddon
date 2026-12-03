package com.yourname.radaraddon.radar;

/** Pure observation/age rules shared by the airborne track file and HUD. */
public final class AirborneTrackQuality {
    public static final byte LIVE = 0;
    public static final byte WEAK = 1;
    public static final byte COAST = 2;
    public static final byte FROZEN = 3;

    public static final float MIN_OBSERVATION = 0.12f;
    public static final float RELIABLE_MIN = 0.55f;
    public static final int MEMORY_TICKS = 160;
    public static final int COAST_FAST_TICKS = 20;
    public static final int COAST_STOP_TICKS = 60;
    public static final int FADE_START_TICKS = 100;
    public static final int DEFAULT_REVISIT_TICKS = 60;

    private AirborneTrackQuality() {}

    public static float clamp(float quality) {
        return Float.isFinite(quality) ? Math.max(0f, Math.min(1f, quality)) : 0f;
    }

    /** pd is the actual echo confidence; a lucky pdPass must not turn a weak return into a firm track. */
    public static float fromEcho(float pd, float snr01, boolean pdPass, boolean jammed) {
        if (jammed) return 0f;
        return clamp(pd);
    }

    /** A full scan may legitimately take 80 ticks on the Sapfir's largest volume. */
    public static int liveTicks(int revisitTicks) {
        return Math.max(50, Math.min(130, Math.max(1, revisitTicks) + 10));
    }

    public static int age(long observed, long now) {
        if (now <= observed) return 0;
        long elapsed = now - observed;
        return elapsed < 0 || elapsed > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) elapsed;
    }

    /**
     * Integrated travel time from the last reliable observation: 1 s at full speed, then
     * a 2 s linear deceleration. Frozen after 60 ticks; total travel is at most v * 2 s.
     * Callers subtract two values when advancing an already-predicted position.
     */
    public static double coastSeconds(long ageTicks) {
        return coastSeconds((double) ageTicks);
    }

    public static double coastSeconds(double ageTicks) {
        double t = Double.isFinite(ageTicks) ? Math.max(0.0, Math.min(COAST_STOP_TICKS, ageTicks)) : 0.0;
        if (t <= COAST_FAST_TICKS) return t / 20.0;
        double d = t - COAST_FAST_TICKS;
        double ramp = COAST_STOP_TICKS - COAST_FAST_TICKS;
        return (COAST_FAST_TICKS + d - d * d / (2.0 * ramp)) / 20.0;
    }

    public static byte state(AirborneTrackSlot slot, long now) {
        if (slot == null) return FROZEN;
        return state(slot.quality, slot.hasReliable, slot.jammed,
                age(slot.lastReliableTick, now), age(slot.observedTick, now), slot.revisitTicks);
    }

    public static byte state(float quality, boolean hasReliable, boolean jammed,
                             int ageTicks, int observationAge, int revisitTicks) {
        int age = Math.max(0, ageTicks);
        if (hasReliable && !jammed && clamp(quality) >= RELIABLE_MIN && age <= liveTicks(revisitTicks)) {
            return LIVE;
        }
        if (age >= COAST_STOP_TICKS) return FROZEN;
        if (!jammed && clamp(quality) >= MIN_OBSERVATION && clamp(quality) < RELIABLE_MIN
                && observationAge <= Math.min(40, liveTicks(revisitTicks))) return WEAK;
        return COAST;
    }

    /** Confidence at one game tick. Network consumers should not age this returned value twice. */
    public static float confidence(AirborneTrackSlot slot, long now) {
        if (slot == null) return 0f;
        return confidence(slot.quality, age(slot.lastReliableTick, now), slot.revisitTicks, slot.jammed);
    }

    public static float confidence(float quality, int ageTicks, int revisitTicks, boolean jammed) {
        int age = Math.max(0, ageTicks);
        if (age >= MEMORY_TICKS) return 0f;
        float q = clamp(quality);
        if (jammed) q = Math.min(q, 0.35f);
        int live = liveTicks(revisitTicks);
        if (age > live) q *= 1f - 0.65f * (age - live) / (MEMORY_TICKS - live);
        if (age > FADE_START_TICKS) q *= (MEMORY_TICKS - age) / (float) (MEMORY_TICKS - FADE_START_TICKS);
        return clamp(q);
    }
}
