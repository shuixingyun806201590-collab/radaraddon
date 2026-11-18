package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM (card 4.4): which clips the layered rig plays for the server's pose, all from data the client already has (pose,
 * the pose before it, moving or not, the gait's clip). Lower layer: stand, run, walk low, strafe left / right, crouch; upper:
 * low ready (the hold clip), aim, reload. Poses the sample does not cover (SIGNAL, PRONE, THROW, DRAG, DOWNED) return NONE and
 * keep the old drawing. Clip names, cycle and strides match tools/ai/build_soldier_rig.py. Pure Java, top-level.
 */
public final class SoldierRigPlan {
    public static final int NONE = -1;
    public static final int STAND = 0, RUN = 1, WALK_LOW = 2, STRAFE_L = 3, STRAFE_R = 4, CROUCH = 5;
    public static final int LOW_READY = 6, AIM = 7, RELOAD = 8, HIGH_READY = 9;
    public static final String[] NAMES = {"stand", "run", "walklow", "strafel", "strafer", "crouch", "hold", "aim", "reload", "highready"};
    /** One stride cycle of the lower loop clips, in clip ticks (1 s); blocks per cycle per clip (4 x reach). */
    public static final float CYCLE_TICKS = 20;
    public static final double[] STRIDE = {0, 1.2, 0.8, 0.64, 0.64, 0};

    private SoldierRigPlan() {}

    public static String model(String kindArt, int clip) {
        return "soldier_" + kindArt + "_rigs_" + NAMES[clip];
    }

    /** True when the sample draws this pose (else the old path). */
    public static boolean covers(int pose) {
        return pose == SoldierPose.HOLD || pose == SoldierPose.WALK || pose == SoldierPose.RUSH || pose == SoldierPose.AIM
                || pose == SoldierPose.RELOAD || pose == SoldierPose.CROUCH;
    }

    /** The lower clip: gaitClip is SoldierGait.CLIP_* (forward / strafe left / right) while moving. */
    public static int lower(int pose, int before, boolean moving, int gaitClip) {
        if (!covers(pose)) return NONE;
        int step = gaitClip == SoldierGait.CLIP_STRAFE_L ? STRAFE_L : gaitClip == SoldierGait.CLIP_STRAFE_R ? STRAFE_R : WALK_LOW;
        switch (pose) {
            case SoldierPose.WALK: case SoldierPose.RUSH: return moving ? RUN : STAND;
            case SoldierPose.CROUCH: return moving ? step : CROUCH;   // ANIM-P: a sideways crouched step (the way back) strafes
            case SoldierPose.AIM: case SoldierPose.RELOAD: return moving ? step : before == SoldierPose.CROUCH ? CROUCH : STAND;
            default: return moving ? WALK_LOW : STAND;   // HOLD (a walk's last 6 ticks after settle included)
        }
    }

    /**
     * SOLDIER-ANIM-P: the lower clip during a peek (SoldierPeekView): moving - the strafe step as before; settled at the spot -
     * standing, kneeling on the even-numbered peeks to the same side (stand and kneel take turns); not peeking: lower() as before.
     */
    public static int lowerPeek(int pose, int before, boolean moving, int gaitClip, boolean peek, int sameSideCount) {
        if (!peek || pose != SoldierPose.AIM || moving) return lower(pose, before, moving, gaitClip);
        return sameSideCount % 2 == 0 ? CROUCH : STAND;
    }

    public static int upper(int pose) {
        if (!covers(pose)) return NONE;
        return pose == SoldierPose.AIM ? AIM : pose == SoldierPose.RELOAD ? RELOAD : LOW_READY;
    }

    /** The upper layer aims (or reloads): the pelvis faces the aim. */
    public static boolean aims(int upper) {
        return upper == AIM || upper == RELOAD;
    }

    public static boolean loops(int lower) {
        return lower == RUN || lower == WALK_LOW || lower == STRAFE_L || lower == STRAFE_R;
    }
}
