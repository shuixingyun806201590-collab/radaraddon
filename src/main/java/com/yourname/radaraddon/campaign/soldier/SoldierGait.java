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

    /**
     * SOLDIER-ANIM-P (review: the peek's slide is not square to the aim - its forward part slid the planted foot): how far the
     * legs turn (Minecraft yaw degrees, + to the right) so that this movement runs along the clip's own axis - forward (or back)
     * for the forward kind, to the side for a strafe; within +-LEG_MAX (the hysteresis keeps it under 55 anyway).
     */
    public static float legOffset(int kind, double f, double s) {
        if (Math.abs(f) + Math.abs(s) < STILL) return 0;
        double phi = Math.toDegrees(Math.atan2(s, f));   // from the facing toward the right hand
        double o = kind == FORWARD ? (f >= 0 ? phi : wrap(phi - 180)) : (s >= 0 ? phi - 90 : phi + 90);
        return (float) Math.max(-LEG_MAX, Math.min(LEG_MAX, wrap(o)));
    }

    public static final double LEG_MAX = 55;

    /**
     * SOLDIER-ANIM2 (card 3.4): the legs' world yaw to approach (Minecraft degrees) - lying (flat > 0): the pelvis' (no turn: one
     * left on a flat body rolls the legs about it); stepping in a loop clip: the movement's (pelvis + legOffset; f, s in the
     * pelvis frame); otherwise kept where it is (review r2 S2). Kept in the world, not against the pelvis: a body turning while
     * it runs (an AI soldier's path, its aim) no longer swings the planted foot round with it (battle2: foot slip in the run).
     */
    public static float legTarget(float currentWorld, float pelvisYaw, boolean steps, boolean loops, float flat, int kind, double f, double s) {
        if (flat > 0) return pelvisYaw;
        if (!steps || !loops) return currentWorld;
        if (kind != FORWARD) return pelvisYaw + legOffset(kind, f, s);
        // r8 (scripted run out and back: a start turning round slid 1.3 blocks): a forward clip runs along the movement either way
        // (backwards: the phase runs back) - the legs take the one nearer their own yaw, so the target does not jump 110 degrees as
        // the movement passes square to the pelvis (the pelvis-frame sign of f flipping)
        double m = pelvisYaw + Math.toDegrees(Math.atan2(s, f));
        double back = m + 180;
        return (float) wrap(Math.abs(wrap(m - currentWorld)) <= Math.abs(wrap(back - currentWorld)) ? m : back);
    }


    /** SOLDIER-ANIM2: the legs' turn from the pelvis for a world yaw, within +-LEG_MAX. */
    public static float legOffsetOf(float legWorld, float pelvisYaw) {
        return (float) Math.max(-LEG_MAX, Math.min(LEG_MAX, wrap(legWorld - pelvisYaw)));
    }

    private static double wrap(double d) {
        d %= 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    /** The phase after moving (f, s) with this kind over a stride of the given length (blocks per full cycle). */
    public static double advance(double phase, int kind, double f, double s, double stride) {
        if (Math.abs(f) + Math.abs(s) < STILL || !(stride > 0)) return phase;
        double d = kind == FORWARD ? f : Math.abs(s);
        double p = (phase + d / stride) % 1.0;
        return p < 0 ? p + 1 : p;
    }
}
