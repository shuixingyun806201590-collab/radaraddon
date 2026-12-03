package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.radar.AirborneTrackQuality;
import com.yourname.radaraddon.radar.AirborneCaptureState;

import java.util.List;

/** Pure presentation rules for measured radar contacts; never resolves a world entity. */
public final class AirborneContactStyle {
    public static final int LIVE = 0;
    public static final int WEAK = 1;
    public static final int COAST = 2;
    public static final int FROZEN = 3;
    public static final double MAX_FRAME_EXTRAP_SECONDS = 0.35;
    /** Conservative display expiry; server capture state itself is never synthesized here. */
    public static final int STABLE_DISPLAY_MAX_AGE_TICKS = 60;

    private AirborneContactStyle() {}

    public static float quality(float value) {
        return Float.isFinite(value) ? Math.max(0f, Math.min(1f, value)) : 0f;
    }

    public static double ageTicks(int observationAge, long elapsedMillis) {
        return Math.max(0, observationAge) + Math.max(0L, elapsedMillis) / 50.0;
    }

    public static boolean freshForStable(int observationAge, long elapsedMillis) {
        return ageTicks(observationAge, elapsedMillis) <= STABLE_DISPLAY_MAX_AGE_TICKS;
    }

    public static boolean degraded(int state, float quality, boolean jammed) {
        return state != LIVE || quality(quality) < AirborneTrackQuality.RELIABLE_MIN || jammed;
    }

    /** Position and instantaneous velocity are already estimated at packet time; do not coast twice. */
    public static double extrapolationSeconds(int state, int observationAge, long elapsedMillis) {
        if (state >= FROZEN || state < LIVE) return 0.0;
        double seconds = Math.min(MAX_FRAME_EXTRAP_SECONDS, Math.max(0L, elapsedMillis) / 1000.0);
        double age = Math.max(0, observationAge);
        if (age >= AirborneTrackQuality.COAST_STOP_TICKS) return 0.0;
        double velocityScale = age <= AirborneTrackQuality.COAST_FAST_TICKS ? 1.0
                : (AirborneTrackQuality.COAST_STOP_TICKS - age)
                / (AirborneTrackQuality.COAST_STOP_TICKS - (double) AirborneTrackQuality.COAST_FAST_TICKS);
        return Math.max(0.0, AirborneTrackQuality.coastSeconds(age + seconds * 20.0)
                - AirborneTrackQuality.coastSeconds(age)) / velocityScale;
    }

    /** Degraded contacts blink without snapping off; all stale contacts eventually fade to zero. */
    public static float opacity(long id, int state, float quality, boolean jammed, int observationAge,
                                long elapsedMillis, long nowMillis, int fadeStartTicks, int memoryTicks) {
        return opacity(id, state, quality, jammed, observationAge, elapsedMillis, nowMillis,
                fadeStartTicks, memoryTicks, false);
    }

    public static float opacity(long id, int state, float quality, boolean jammed, int observationAge,
                                long elapsedMillis, long nowMillis, int fadeStartTicks, int memoryTicks,
                                boolean captureDegraded) {
        double age = ageTicks(observationAge, elapsedMillis);
        if (memoryTicks <= 0 || age >= memoryTicks) return 0f;
        double fadeStart = Math.min(Math.max(0, fadeStartTicks), memoryTicks - 1);
        double fade = age <= fadeStart ? 1.0 : (memoryTicks - age) / (memoryTicks - fadeStart);
        float q = quality(quality);
        double strength = 0.45 + 0.55 * q;
        if (captureDegraded || degraded(state, q, jammed)) {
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
        // A visible memory plot is a valid reacquisition request, never proof of a stable lock.
        return state >= LIVE && state <= FROZEN && Double.isFinite(ageTicks)
                && ageTicks >= 0 && ageTicks < memoryTicks;
    }

    /** Server capture state is separate from the motion/visual degradation state above. */
    public static String captureLabel(int state, float progress) {
        return switch (state) {
            case AirborneCaptureState.CANDIDATE -> "CAND";
            case AirborneCaptureState.ACQUIRING -> "ACQ " + Math.round(quality(progress) * 100f) + "%";
            case AirborneCaptureState.TRACKING -> "TRACK";
            case AirborneCaptureState.MEMORY -> "MEM";
            default -> "LOST";
        };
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

    /** Preserve a newly handed-off WSO cue at the front without exceeding the fitted radar's budget. */
    public static void prioritizeCue(List<Long> cues, long priorityId, int limit) {
        if (priorityId != 0L && !cues.contains(priorityId)) cues.add(0, priorityId);
        int maximum = Math.max(0, limit);
        if (cues.size() > maximum) cues.subList(maximum, cues.size()).clear();
    }

    public static int tableOffset(int current, int entries, int visibleRows) {
        return Math.max(0, Math.min(current, Math.max(0, entries - Math.max(1, visibleRows))));
    }

    /** Keep selection by target identity when candidates reorder or a smaller fit prunes the list. */
    public static int tableSelection(long selectedId, List<Long> candidates) {
        return selectedId == 0L || candidates == null ? -1 : candidates.indexOf(selectedId);
    }

    public static int tableRowTop(int tableY, int row, int rowHeight) {
        return tableY + 1 + row * rowHeight;
    }

    /** The painted row rectangle is half-open; its lower border cannot select an invisible next row. */
    public static int tableRowAt(double y, int tableY, int rowHeight, int visibleRows) {
        if (!Double.isFinite(y) || rowHeight <= 0 || visibleRows <= 0) return -1;
        double relative = y - tableRowTop(tableY, 0, rowHeight);
        return relative < 0 || relative >= (double) rowHeight * visibleRows ? -1 : (int) (relative / rowHeight);
    }
}
