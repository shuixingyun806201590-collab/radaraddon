package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM (card 4.4): the legs' clip and phase from the soldier's movement in the pelvis frame. Forward f (along the pelvis'
 * facing) and side s (to its right); theta = atan2(|s|, |f|) folded to 0..90 degrees (walking backwards is still the forward kind).
 * The kind switches with hysteresis: forward -> strafe above STRAFE_IN degrees, strafe -> forward below STRAFE_OUT. The phase
 * (0..1, left foot down at 0, right at 0.5 in every clip) advances by the signed forward component (backwards: back) or by |s|
 * on a strafe, over the clip's stride; it stands still when the soldier does. Pure Java, top-level.
 */
public final class SoldierGait {
    public static final int FORWARD = 0, STRAFE = 1;
    public static final int CLIP_FORWARD = 0, CLIP_STRAFE_L = 1, CLIP_STRAFE_R = 2;
    public static final double STRAFE_IN = 55, STRAFE_OUT = 35;
    /** Movement under this (blocks this frame) counts as standing: nothing changes. */
    static final double STILL = 1e-4;

    private SoldierGait() {}

    /**
     * Movement (dx, dz) in the pelvis frame: {f, s}. Minecraft yaw: 0 faces +z, the facing is (-sin, cos); the right hand is
     * (-cos, -sin).
     */
    public static double[] local(double dx, double dz, float pelvisYawDeg) {
        double a = Math.toRadians(pelvisYawDeg), sin = Math.sin(a), cos = Math.cos(a);
        double f = -dx * sin + dz * cos;
        double s = -dx * cos - dz * sin;
        return new double[]{f, s};
    }

    /** The kind after this frame's movement (f, s), from the current kind (hysteresis). */
    public static int kind(int current, double f, double s) {
        if (Math.abs(f) + Math.abs(s) < STILL) return current;
        double theta = Math.toDegrees(Math.atan2(Math.abs(s), Math.abs(f)));
        if (current == FORWARD && theta > STRAFE_IN) return STRAFE;
        if (current == STRAFE && theta < STRAFE_OUT) return FORWARD;
        return current;
    }

    /** The clip a kind plays: forward, or the strafe to the side moved toward (the last side when standing). */
    public static int clip(int kind, double s, int lastClip) {
        if (kind == FORWARD) return CLIP_FORWARD;
        if (s > STILL) return CLIP_STRAFE_R;
        if (s < -STILL) return CLIP_STRAFE_L;
        return lastClip == CLIP_FORWARD ? CLIP_STRAFE_R : lastClip;
    }

    /** The phase after moving (f, s) with this kind over a stride of the given length (blocks per full cycle). */
    public static double advance(double phase, int kind, double f, double s, double stride) {
        if (Math.abs(f) + Math.abs(s) < STILL || !(stride > 0)) return phase;
        double d = kind == FORWARD ? f : Math.abs(s);
        double p = (phase + d / stride) % 1.0;
        return p < 0 ? p + 1 : p;
    }
}
