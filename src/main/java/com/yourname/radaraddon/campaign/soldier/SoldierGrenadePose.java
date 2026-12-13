package com.yourname.radaraddon.campaign.soldier;

/** Shared grenade action clock. Pure Java: the server releases on the same tick the client hand opens. */
public final class SoldierGrenadePose {
    public static final int LENGTH = 32, RELEASE = 18, DRAW = 6;
    /** Model-space hand anchor sampled from both authored clips at RELEASE (feet origin, forward = -Z). */
    public static final double RELEASE_HAND_X = 0.2612, RELEASE_HAND_Y = 1.7050, RELEASE_HAND_Z = -0.3913;

    private SoldierGrenadePose() {}

    public static float clipTick(float age) {
        return !Float.isFinite(age) ? 0 : Math.max(0, Math.min(LENGTH, age));
    }

    /** A successful server release, not the local clock alone, removes the held item. */
    public static boolean inHand(boolean active, boolean released, float age) {
        return active && !released && clipTick(age) >= DRAW;
    }

    public static boolean onBelt(boolean active, boolean released, float age, int remaining) {
        return remaining > 0 && (!active || !released && clipTick(age) < DRAW);
    }

    /** Legacy renderer: the same shortest-angle blend used by SamNode, applied to a sampled track-only clip. */
    public static void blend(float[] from, float weight, float[] frame) {
        if (from == null || frame == null || from.length != frame.length || weight >= 1) return;
        float w = Math.max(0, weight);
        for (int n = 0; n + 9 <= frame.length; n += 9) {
            for (int i = 0; i < 9; i++) {
                int j = n + i;
                frame[j] = i >= 3 && i <= 5 ? SoldierBlend.angle(from[j], frame[j], w)
                        : from[j] + (frame[j] - from[j]) * w;
            }
        }
    }
}
