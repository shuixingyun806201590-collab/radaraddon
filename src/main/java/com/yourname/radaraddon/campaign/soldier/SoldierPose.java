package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: the soldier's four art poses and the client clock that blends them. The server only says which pose the soldier is
 * in (entity data); the client knows when it changed and turns that into "which clip, which tick": hold and walk loop (48 / 24
 * ticks), the aim clip (72 ticks: raise 0-24, shouldered 24-48, lower 48-72) raises on entry, stays shouldered and lowers on the
 * way out, the reload clip (64 ticks) plays once. Leaving aim for a reload lowers fast so the reload still fits the server's 64
 * ticks.
 * <p>
 * SOLDIER-4A (PL-022): seven more poses - SIGNAL (a hand sign, once), CROUCH / RUSH / DRAG (stride loops), PRONE (drop, then
 * hold), THROW (once), DOWNED (hold). Their art comes with SOLDIER-4F; until a pose's model exists the renderer draws its
 * {@link #fallback} (and lays PRONE / DOWNED flat itself). Pure Java (no Minecraft), top-level.
 */
public final class SoldierPose {
    public static final int HOLD = 0, WALK = 1, AIM = 2, RELOAD = 3,
            SIGNAL = 4, CROUCH = 5, RUSH = 6, PRONE = 7, THROW = 8, DRAG = 9, DOWNED = 10;
    public static final int CLIMB = 11, CROUCH_WALK = 12, LAST = CROUCH_WALK;
    public static final int CLIMB_TICKS = 18;
    public static boolean crouching(int pose) { return pose == CROUCH || pose == CROUCH_WALK; }
    /** SOLDIER-4A clip lengths (ticks; SOLDIER-4F card): sign, crouch / rush / drag stride, drop to prone, throw. */
    public static final float SIGNAL_LEN = 20, CROUCH_LOOP = 16, RUSH_LOOP = 10, DRAG_LOOP = 20, PRONE_DROP = 12, THROW_LEN = 18;
    public static final float HOLD_LOOP = 48, WALK_LOOP = 24, AIM_LEN = 72, RELOAD_LEN = 64;
    public static final float RAISE_END = 24, LOWER_START = 48, SHOULDERED = 36;
    /**
     * Lowering out of aim: normally the clip's own 24 ticks; before a reload only this many. SOLDIER-4A-S: 16 (was 8): at three
     * times speed the MG's lowering swung a limb about 57 deg a tick (measured; the clip's own peak is about 19 deg/tick at 1x);
     * at 24/16 it stays under 30, and the reload after it (64 ticks in all, the server's) plays at 64/48 of its speed.
     */
    public static final float LOWER = 24, LOWER_FAST = 16;
    /** Vanilla walk animation units per stride cycle (limb swing 0.6662 rad per unit). */
    public static final float STRIDE = (float) (2 * Math.PI / 0.6662);

    private SoldierPose() {}

    /** SOLDIER-4A-S: a walk / rush must last this many ticks before it may stop to hold / crouch (no walk-stop-walk flicker). */
    public static final int DWELL = 6;

    /**
     * SOLDIER-4A-S: the pose to write this tick. Only stopping is held back: from WALK or RUSH to HOLD or CROUCH while the walk
     * has lasted under {@link #DWELL} ticks; starting to move and every change into or out of the other poses (aim, reload,
     * prone, sign, throw, drag, downed) goes through at once.
     */
    public static int settle(int current, int wanted, int heldTicks) {
        current = clamp(current);
        wanted = clamp(wanted);
        boolean moving = current == WALK || current == RUSH, stopping = wanted == HOLD || wanted == CROUCH;
        return moving && stopping && heldTicks < DWELL ? current : wanted;
    }

    public static int clamp(int pose) {
        return pose >= HOLD && pose <= LAST ? pose : HOLD;
    }

    /** The pose to draw while this pose's own model is missing (the four delivered poses map to themselves). */
    public static int fallback(int pose) {
        switch (clamp(pose)) {
            case SIGNAL: case THROW: return AIM;
            case CROUCH_WALK: case CROUCH: case RUSH: case DRAG: return WALK;
            case CLIMB: return HOLD;
            case PRONE: case DOWNED: return HOLD;
            default: return clamp(pose);
        }
    }

    /** Lies on the ground (the renderer lays a fallback model flat). */
    public static boolean flat(int pose) {
        pose = clamp(pose);
        return pose == PRONE || pose == DOWNED;
    }

    /**
     * The clip to draw now: {pose of the model, tick into its clip}.
     *
     * @param pose     pose the server says now
     * @param before   pose before the last change
     * @param since    ticks since the last change (partial ticks included)
     * @param age      entity age in ticks (hold loop)
     * @param walk     vanilla walk animation position (walk loop follows the feet, not the clock)
     */
    public static float[] frame(int pose, int before, float since, float age, float walk) {
        return frame(pose, before, since, age, walk, false);
    }

    /** As above; still: the soldier stands still (a crouch holds its first frame). */
    public static float[] frame(int pose, int before, float since, float age, float walk, boolean still) {
        pose = clamp(pose);
        before = clamp(before);
        since = Math.max(0, since);
        // SOLDIER-4A: back to aim from a hand sign / throw: the weapon never came down - straight to shouldered
        // (AIM after AIM only happens in the renderer's fallback for SIGNAL / THROW: same rule)
        if (pose == AIM && (before == SIGNAL || before == THROW || before == AIM)) return new float[]{AIM, SHOULDERED};
        // The original clip still spans 24 frames. Match the twelve-tick aim transition at double speed.
        if (pose == AIM) since *= 2;
        if (pose == AIM) return new float[]{AIM, since < RAISE_END ? since : SHOULDERED};
        // An interjected gesture starts now; AIM's 24-tick lowering used to swallow an entire 18-tick throw.
        if (pose == SIGNAL) return new float[]{SIGNAL, Math.min(SIGNAL_LEN, since)};
        if (pose == THROW) return new float[]{THROW, Math.min(THROW_LEN, since)};
        if (pose == CLIMB) return new float[]{HOLD, 0};
        if (pose == CROUCH_WALK) return new float[]{CROUCH, mod(walk / STRIDE * CROUCH_LOOP, CROUCH_LOOP)};
        if (before == AIM) {
            float lower = pose == RELOAD ? LOWER_FAST : LOWER;
            if (since < lower) return new float[]{AIM, LOWER_START + since * (LOWER / lower)};
            if (pose == RELOAD) {
                float t = (since - lower) * RELOAD_LEN / (RELOAD_LEN - lower);
                return new float[]{RELOAD, Math.min(RELOAD_LEN, t)};
            }
        }
        switch (pose) {
            case RELOAD: return new float[]{RELOAD, Math.min(RELOAD_LEN, since)};
            case WALK: return new float[]{WALK, mod(walk / STRIDE * WALK_LOOP, WALK_LOOP)};
            case SIGNAL: return new float[]{SIGNAL, Math.min(SIGNAL_LEN, since)};
            case THROW: return new float[]{THROW, Math.min(THROW_LEN, since)};
            case CROUCH: return new float[]{CROUCH, still ? 0 : mod(walk / STRIDE * CROUCH_LOOP, CROUCH_LOOP)};
            case RUSH: return new float[]{RUSH, mod(walk / STRIDE * RUSH_LOOP, RUSH_LOOP)};
            case DRAG: return new float[]{DRAG, mod(walk / STRIDE * DRAG_LOOP, DRAG_LOOP)};
            case PRONE: return new float[]{PRONE, Math.min(PRONE_DROP, since)};
            case DOWNED: return new float[]{DOWNED, 0};
            default: return new float[]{HOLD, mod(age, HOLD_LOOP)};
        }
    }

    public static float mod(float a, float m) {
        float r = a % m;
        return r < 0 ? r + m : r;
    }
}

