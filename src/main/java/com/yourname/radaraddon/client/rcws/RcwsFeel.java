package com.yourname.radaraddon.client.rcws;

/**
 * Client feel of the RCWS screen (PL-002 R4): WASD slew curve, field-of-view steps, sensitivity steps
 * and the TV / white-hot / black-hot channel cycle. Pure, so it is tested without Minecraft.
 *
 * <p>Slew: holding a key ramps the turn rate from a fine start to full speed; releasing stops at once
 * (no coasting). Narrow fields of view slow the turret so a target stays steerable at NFOV.
 */
public final class RcwsFeel {
    /** Field-of-view steps, wide to narrow (degrees, vertical). One wheel notch moves one step. */
    public static final float[] FOV_DEG = {40.0F, 12.0F, 4.0F};
    public static final String[] FOV_NAME = {"WFOV", "MFOV", "NFOV"};
    /** RcwsFeedCapture shows {@code 70 / zoom} degrees. */
    public static final float FEED_BASE_FOV = 70.0F;

    /** Same range and step as the scope item's stored sensitivity (RcwsActionPacket op 5 clamp). */
    public static final float SENS_MIN = 0.05F;
    public static final float SENS_MAX = 4.0F;
    public static final float SENS_STEP = 0.05F;
    public static final float SENS_DEFAULT = 0.4F;

    /** Degrees per tick at sensitivity 1, full ramp, widest view (the old fixed step was sens * 4). */
    public static final float BASE_DEG_PER_TICK = 4.0F;
    /** Rate on the first held tick, as a fraction of the base: a tap is a fine nudge. */
    public static final float RAMP_START = 0.2F;
    /** Rate once fully ramped. */
    public static final float RAMP_TOP = 1.5F;
    /** Ticks from the first held tick to full rate (smoothstep in between). */
    public static final int RAMP_TICKS = 16;
    /** Narrowest view keeps at least this fraction of the wide-view rate. */
    public static final float FOV_SCALE_MIN = 0.2F;
    static final int HELD_CAP = 10_000;

    private RcwsFeel() {}

    /** -1, 0 or +1 from a pair of keys; both or neither held is 0 (stop). */
    public static int axis(boolean negative, boolean positive) {
        return (positive ? 1 : 0) - (negative ? 1 : 0);
    }

    /**
     * Signed hold counter: grows while the same direction is held, restarts at +-1 on a reversal and is
     * 0 the moment the keys are released, so the turret never coasts.
     */
    public static int nextHeld(int held, int axis) {
        if (axis == 0) return 0;
        if (Integer.signum(held) != axis) return axis;
        return Math.max(-HELD_CAP, Math.min(HELD_CAP, held + axis));
    }

    /** Rate multiplier after {@code heldTicks} ticks held (0 when not held). */
    public static float ramp(int heldTicks) {
        int t = Math.abs(heldTicks);
        if (t <= 0) return 0.0F;
        float u = Math.min(1.0F, (t - 1) / (float) RAMP_TICKS);
        float s = u * u * (3.0F - 2.0F * u);
        return RAMP_START + (RAMP_TOP - RAMP_START) * s;
    }

    /** Slower when zoomed in: sqrt of the field-of-view ratio to the widest step. */
    public static float fovScale(float fovDeg) {
        if (!(fovDeg > 0.0F)) return 1.0F;
        float r = (float) Math.sqrt(fovDeg / FOV_DEG[0]);
        return Math.max(FOV_SCALE_MIN, Math.min(1.0F, r));
    }

    /** Degrees to turn this tick on one axis. */
    public static float step(int held, float sens, float fovDeg) {
        if (held == 0) return 0.0F;
        return Integer.signum(held) * sanitizeSens(sens) * BASE_DEG_PER_TICK * ramp(held) * fovScale(fovDeg);
    }

    public static int clampFov(int step) {
        return Math.max(0, Math.min(FOV_DEG.length - 1, step));
    }

    public static float fovDeg(int step) {
        return FOV_DEG[clampFov(step)];
    }

    public static String fovName(int step) {
        return FOV_NAME[clampFov(step)];
    }

    /** The zoom value RcwsFeedCapture expects for a step. */
    public static float zoomFor(int step) {
        return FEED_BASE_FOV / fovDeg(step);
    }

    /** Wheel up narrows the view by one step per notch; clamps at both ends. */
    public static int fovAfterScroll(int step, int notches) {
        return clampFov(clampFov(step) + notches);
    }

    /** Whole notches in an accumulated wheel delta (track pads send fractions). Rounds toward zero. */
    public static int wholeNotches(double accumulated) {
        if (!Double.isFinite(accumulated)) return 0;
        return (int) accumulated;
    }

    public static float sanitizeSens(float sens) {
        if (!Float.isFinite(sens)) return SENS_DEFAULT;
        return Math.max(SENS_MIN, Math.min(SENS_MAX, sens));
    }

    /** Ctrl+wheel: one notch is one 0.05 step, snapped to the grid so repeated notches do not drift. */
    public static float nudgeSens(float sens, int notches) {
        float base = sanitizeSens(sens);
        int idx = Math.round(base / SENS_STEP) + notches;
        return sanitizeSens(idx * SENS_STEP);
    }

    /** 0..1 position of a sensitivity on the rail bar. */
    public static float sensFraction(float sens) {
        return (sanitizeSens(sens) - SENS_MIN) / (SENS_MAX - SENS_MIN);
    }

    /** N cycles TV (0) -> white-hot (1) -> black-hot (2) -> TV, like the pod. */
    public static int nextChannel(int channel) {
        return (Math.floorMod(channel, 3) + 1) % 3;
    }

    public static int channel(boolean thermal, boolean blackHot) {
        if (!thermal) return 0;
        return blackHot ? 2 : 1;
    }

    /**
     * Vertical pixel offset (below the lower reticle arm) of range mark {@code index} (0 = 500 m).
     * With gravity the mark sits at that distance's drop; flat-fire rounds (gravity 0, the current
     * RcwsBallistics specs) get evenly spaced reference marks.
     */
    public static int rangeMarkOffset(int index, double gravity, double speedMps, double fovDeg, int feedH) {
        int even = 6 + index * 10;
        if (!(gravity > 1.0E-9) || !(speedMps > 0.0) || !(fovDeg > 0.0) || feedH <= 0) return even;
        double d = 500.0 * (index + 1);
        double t = d / speedMps;
        double drop = 0.5 * gravity * t * t;
        double ang = Math.toDegrees(Math.atan2(drop, d));
        int px = (int) Math.round(ang / fovDeg * feedH);
        return Math.max(even, px);
    }
}
