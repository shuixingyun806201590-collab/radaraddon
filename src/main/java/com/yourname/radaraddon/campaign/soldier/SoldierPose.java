package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: the soldier's four art poses and the client clock that blends them. The server only says which pose the soldier is
 * in (entity data); the client knows when it changed and turns that into "which clip, which tick": hold and walk loop (48 / 24
 * ticks), the aim clip (72 ticks: raise 0-24, shouldered 24-48, lower 48-72) raises on entry, stays shouldered and lowers on the
 * way out, the reload clip (64 ticks) plays once. Leaving aim for a reload lowers fast so the reload still fits the server's 64
 * ticks. Pure Java (no Minecraft), top-level.
 */
public final class SoldierPose {
    public static final int HOLD = 0, WALK = 1, AIM = 2, RELOAD = 3;
    public static final float HOLD_LOOP = 48, WALK_LOOP = 24, AIM_LEN = 72, RELOAD_LEN = 64;
    public static final float RAISE_END = 24, LOWER_START = 48, SHOULDERED = 36;
    /** Lowering out of aim: normally the clip's own 24 ticks; before a reload only this many (three times as fast). */
    public static final float LOWER = 24, LOWER_FAST = 8;
    /** Vanilla walk animation units per stride cycle (limb swing 0.6662 rad per unit). */
    public static final float STRIDE = (float) (2 * Math.PI / 0.6662);

    private SoldierPose() {}

    public static int clamp(int pose) {
        return pose >= HOLD && pose <= RELOAD ? pose : HOLD;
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
        pose = clamp(pose);
        before = clamp(before);
        since = Math.max(0, since);
        if (pose == AIM) return new float[]{AIM, since < RAISE_END ? since : SHOULDERED};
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
            default: return new float[]{HOLD, mod(age, HOLD_LOOP)};
        }
    }

    public static float mod(float a, float m) {
        float r = a % m;
        return r < 0 ? r + m : r;
    }
}
