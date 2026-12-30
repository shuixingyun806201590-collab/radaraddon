package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM (card 4.4): which clips the layered rig plays for the server's pose, all from data the client already has (pose,
 * the pose before it, moving or not, the gait's clip). Lower layer: stand, run, walk low, strafe left / right, crouch; upper:
 * low ready (the hold clip), aim, reload, high ready, and (SOLDIER-ANIM2) sign and throw. SOLDIER-ANIM2: every pose of every
 * kind (PRONE / DOWNED laid flat by the renderer); a clip a kind lacks is low ready (clipFor). Clip names, cycle and strides match tools/ai/build_soldier_rig.py. Pure Java, top-level.
 */
public final class SoldierRigPlan {
    public static final int NONE = -1;
    public static final int STAND = 0, RUN = 1, WALK_LOW = 2, STRAFE_L = 3, STRAFE_R = 4, CROUCH = 5;
    public static final int LOW_READY = 6, AIM = 7, RELOAD = 8, HIGH_READY = 9, SIGNAL = 10, THROW = 11;
    public static final String[] NAMES = {"stand", "run", "walklow", "strafel", "strafer", "crouch", "hold", "aim", "reload", "highready", "signal", "throw"};
    /** One stride cycle of the lower loop clips, in clip ticks (1 s); blocks per cycle per clip (4 x reach). */
    public static final float CYCLE_TICKS = 20;
    public static final double[] STRIDE = {0, 2.55, 1.35, 0.64, 0.64, 0};
    /** SOLDIER-ANIM2 (card 3.2, r6 S1): the longest blend into the hand sign (its 20 ticks keep the hand up >= 4). */
    public static final int SIGNAL_BLEND_MAX = 6;

    private SoldierRigPlan() {}

    public static String model(String kindArt, int clip) {
        return "soldier_" + kindArt + "_rigs_" + NAMES[clip];
    }

    /**
     * SOLDIER-ANIM2 (card 3.2): the clips each kind's art has (tools/ai/soldier-tests/rig_kinds.txt is the builder's copy):
     * every kind every clip, but the launchers (verba, rpg) have no reload and no high ready.
     */
    public static boolean has(int kind, int clip) {
        if (clip < 0 || clip >= NAMES.length) return false;
        if (clip == RELOAD || clip == HIGH_READY) return !SoldierKind.launcher(SoldierKind.clamp(kind));
        return true;
    }

    /** The clip drawn for a wanted one: the kind's own, else low ready. */
    public static int clipFor(int kind, int clip) {
        return has(kind, clip) ? clip : LOW_READY;
    }

    /** SOLDIER-ANIM2: the model id for a kind's clip (the one exit clipFor is applied at). */
    public static String model(int kind, int clip) {
        return model(SoldierKind.ART[SoldierKind.clamp(kind)], clipFor(kind, clip));
    }

    /** Every pose is drawn by the layered rig (SOLDIER-ANIM2; the sample covered six). */
    public static boolean covers(int pose) {
        return pose >= SoldierPose.HOLD && pose <= SoldierPose.LAST;
    }

    /** SOLDIER-ANIM2: a hand sign or a throw - spoken over an aim, the stance under it carries on. */
    static boolean interject(int pose) {
        return pose == SoldierPose.SIGNAL || pose == SoldierPose.THROW;
    }

    static boolean armed(int pose) {
        return pose == SoldierPose.AIM || pose == SoldierPose.RELOAD;
    }

    /**
     * SOLDIER-ANIM2 (card 3.2, S4): the pose a static stance looks back at. carried is the last one (the renderer keeps it); a
     * sign or throw over an aim / reload / sign, and an aim / reload after an aim / reload / sign, keep it; otherwise the pose
     * before. Kneeling (CROUCH) or standing follows from it (lower()).
     */
    public static int stance(int carried, int pose, int before) {
        if (interject(pose) && (interject(before) || armed(before))) return carried;
        if (armed(pose) && (interject(before) || armed(before))) return carried;
        return before;
    }

    /** SOLDIER-ANIM2: a peek's settled stance written back to the carried one (stand: HOLD, kneel: CROUCH). */
    public static int stanceOf(int lowerClip) {
        return lowerClip == CROUCH ? SoldierPose.CROUCH : SoldierPose.HOLD;
    }

    /**
     * SOLDIER-ANIM2 (card 3.2): the upper clip and its tick. A sign / throw plays its own clip from the change (not the aim's
     * lowering); otherwise f0 / f1 from SoldierPose.frame: aim at the shouldered frame, reload on the clip's clock, else low
     * ready breathing on the age. A kind without the clip (clipFor) breathes too.
     */
    public static float[] upperPick(int kind, int pose, float since, float age, float f0, float f1) {
        int clip;
        float tick;
        if (pose == SoldierPose.SIGNAL) { clip = SIGNAL; tick = Math.max(0, Math.min(SoldierPose.SIGNAL_LEN, since)); }
        else if (pose == SoldierPose.THROW) { clip = THROW; tick = Math.max(0, Math.min(SoldierPose.THROW_LEN, since)); }
        else if (pose == SoldierPose.AIM) { clip = AIM; tick = SoldierPose.SHOULDERED; }
        else if (pose == SoldierPose.RELOAD) { clip = RELOAD; tick = (int)f0 == SoldierPose.RELOAD ? f1 : Math.max(0, since); }
        else { clip = LOW_READY; tick = SoldierPose.mod(age, SoldierPose.HOLD_LOOP); }
        if (clipFor(kind, clip) == LOW_READY && clip != LOW_READY) tick = SoldierPose.mod(age, SoldierPose.HOLD_LOOP);
        return new float[]{clip, tick};
    }

    /**
     * SOLDIER-ANIM2 (card 3.2, review Q2): the shortest blend (ticks) for a clip pair of a kind's layer, from the builder's
     * transition simulation (tools/ai/soldier-tests/rig_blend.txt); 0: SoldierRig.blendTicks alone.
     */
    public static int minBlend(int kind, boolean upper, int from, int to) {
        String k = SoldierKind.ART[SoldierKind.clamp(kind)];
        for (String[] e : MIN_BLEND)
            if (e[0].equals(k) && e[1].equals(upper ? "upper" : "lower") && e[2].equals(name(from)) && e[3].equals(name(to))) return Integer.parseInt(e[4]);
        return 0;
    }

    private static String name(int clip) {
        return clip >= 0 && clip < NAMES.length ? NAMES[clip] : "";
    }

    /** rig_blend.txt (build_soldier_rig.py writes it; the offline test compares the two). */
    static final String[][] MIN_BLEND = {
            {"rifle", "lower", "stand", "run", "5"}, {"rifle", "lower", "stand", "walklow", "5"}, {"rifle", "upper", "reload", "highready", "5"},
            {"lmg", "lower", "stand", "run", "5"}, {"lmg", "lower", "stand", "walklow", "5"}, {"lmg", "upper", "reload", "aim", "6"},
            {"lmg", "upper", "reload", "highready", "6"}, {"lmg", "upper", "reload", "signal", "6"},
            {"sniper", "lower", "stand", "run", "5"}, {"sniper", "lower", "stand", "walklow", "5"},
            {"verba", "lower", "stand", "run", "5"}, {"verba", "lower", "stand", "walklow", "5"}, {"verba", "upper", "throw", "hold", "5"},
            {"rpg", "lower", "stand", "run", "5"}, {"rpg", "lower", "stand", "walklow", "5"}, {"rpg", "upper", "throw", "hold", "5"},
    };

    /** The table's rows (the offline test compares them with rig_blend.txt). */
    public static String[][] minBlendRows() {
        return MIN_BLEND.clone();
    }

    /** The lower clip: gaitClip is SoldierGait.CLIP_* (forward / strafe left / right) while moving. */
    public static int lower(int pose, int before, boolean moving, int gaitClip) {
        if (!covers(pose)) return NONE;
        int step = gaitClip == SoldierGait.CLIP_STRAFE_L ? STRAFE_L : gaitClip == SoldierGait.CLIP_STRAFE_R ? STRAFE_R : WALK_LOW;
        switch (pose) {
            case SoldierPose.WALK: case SoldierPose.RUSH: return moving ? RUN : STAND;
            case SoldierPose.CROUCH: return moving ? step : CROUCH;   // ANIM-P: a sideways crouched step (the way back) strafes
            // SOLDIER-ANIM2: a sign / throw stands or kneels as the stance under it (before = SoldierRigPlan.stance)
            case SoldierPose.AIM: case SoldierPose.RELOAD: case SoldierPose.SIGNAL: case SoldierPose.THROW:
                return moving ? step : before == SoldierPose.CROUCH ? CROUCH : STAND;
            case SoldierPose.PRONE: case SoldierPose.DOWNED: return STAND;   // laid flat by the renderer (SoldierRig.flatStep)
            default: return moving ? WALK_LOW : STAND;   // HOLD (a walk's last 6 ticks after settle included), DRAG (backwards: signed phase)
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
        return pose == SoldierPose.AIM ? AIM : pose == SoldierPose.RELOAD ? RELOAD : pose == SoldierPose.SIGNAL ? SIGNAL
                : pose == SoldierPose.THROW ? THROW : LOW_READY;
    }

    /**
     * SOLDIER-ANIM2 (r8, battle2: a soldier walking low stopped for a tick and walked on - the new start began at phase 0 while the
     * stop's blend still played the walk underneath; 0.79 blocks slid): when the lower clip goes back to the loop the running blend
     * plays as its live source (liveFrom), that source's phase carries on; else the phase as startPhase gave it.
     */
    public static double backTo(int liveFrom, int lower, double livePhase, double phase) {
        return liveFrom >= 0 && liveFrom == lower ? livePhase : phase;
    }

    /**
     * SOLDIER-ANIM2 (r8, card review M2: 28 of battle2's 91 chained transitions had a one-frame stand / kneel in the middle - run ->
     * stand -> run): the lower clip drawn - a loop drawn goes to a static clip only once that has been wanted STATIC_HOLD ticks.
     */
    public static int settle(int drawn, int want, float wantedFor) {
        return loops(drawn) && !loops(want) && wantedFor < STATIC_HOLD ? drawn : want;
    }

    public static final float STATIC_HOLD = 1;

    /**
     * SOLDIER-ANIM2 (r8, battle2: a stop or a gait switch at running speed slid the planted foot by the body's whole travel over
     * the blend - the source frame stood frozen while the body moved on): the lower blend's source keeps playing when it is a loop
     * not itself in a blend; -1 (the frame drawn last, frozen) for the first frame, a static source, or a blend begun inside
     * another (two clips under it).
     */
    public static int liveSource(boolean first, boolean blending, int fromLower) {
        return !first && !blending && loops(fromLower) ? fromLower : -1;
    }

    /**
     * SOLDIER-ANIM2 (r8, battle2): the gait kind the lower clip steps along - sideways for the strafes, forward for the rest. The
     * legs' turn and the phase follow the clip drawn, not the movement's kind: a run (WALK / RUSH) or walk-low (HOLD) is drawn
     * while that kind's hysteresis still says strafe, and its legs turned for a strafe stood 90 degrees off the motion.
     */
    public static int legKind(int lower) {
        return lower == STRAFE_L || lower == STRAFE_R ? SoldierGait.STRAFE : SoldierGait.FORWARD;
    }

    /** The upper layer aims (or reloads, signs, throws - SOLDIER-ANIM2): the pelvis faces the aim. The clip before clipFor. */
    public static boolean aims(int upper) {
        return upper == AIM || upper == RELOAD || upper == SIGNAL || upper == THROW;
    }

    /**
     * SOLDIER-ANIM2: the gait's phase when the lower clip changes - a loop started from standing (or nothing) starts with the
     * left foot down (phase 0, as the transition simulation assumes); from one loop to another the phase carries on, shifted by
     * SWITCH_SIDE (forward <-> sideways) or SWITCH_REVERSE (left <-> right); run <-> walk low as is (SWITCH_FORWARD) - the
     * shifts the simulation finds with the least planted-foot slip, the source playing on under the blend (r8: liveSource).
     */
    public static double startPhase(int prevLower, int lower, double phase) {
        if (!loops(lower)) return phase;
        if (!loops(prevLower)) return 0;
        if (prevLower == lower) return phase;
        boolean sideA = prevLower == STRAFE_L || prevLower == STRAFE_R, sideB = lower == STRAFE_L || lower == STRAFE_R;
        double shift = sideA != sideB ? SWITCH_SIDE : sideA ? SWITCH_REVERSE : SWITCH_FORWARD;
        return (phase + shift) % 1.0;
    }

    /** rig_sim.py's SWITCH_PHASE (the builder's search). */
    public static final double SWITCH_FORWARD = 0.0, SWITCH_SIDE = 0.625, SWITCH_REVERSE = 0.3125;

    public static boolean loops(int lower) {
        return lower == RUN || lower == WALK_LOW || lower == STRAFE_L || lower == STRAFE_R;
    }
}
