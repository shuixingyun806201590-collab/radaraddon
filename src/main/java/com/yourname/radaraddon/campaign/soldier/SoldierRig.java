package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM (card 4.4): one frame of the layered rig. Per node nine floats (px, py, pz, rx, ry, rz, sx, sy, sz: the track
 * values SamNode adds to the rest, as 4A-S's blend arrays). The lower layer (pelvis and the legs) comes from the lower clip, the
 * upper (spine and everything under it) from the upper clip, by a mask; then the spine twists toward the aim (the part of
 * aim - pelvis within +-TWIST_MAX; the pelvis turns for the rest) and the recoil kicks the spine and the chest back (positive Rx
 * tips the head toward +z, the back: the art faces -Z). Sampling the clips (gson tracks) is SamModels'; this class only mixes
 * arrays. Pure Java, top-level.
 */
public final class SoldierRig {
    public static final int STRIDE = 9;
    public static final float TWIST_MAX = 60;
    /** Recoil at full kick (degrees): spine, chest. */
    public static final float KICK_SPINE = 4, KICK_TORSO = 6;

    private SoldierRig() {}

    /** out = for each node: upper[node] when isUpper[node], else lower[node]. */
    public static void merge(float[] lower, float[] upper, boolean[] isUpper, float[] out) {
        for (int n = 0; n < isUpper.length; n++) {
            float[] src = isUpper[n] ? upper : lower;
            System.arraycopy(src, n * STRIDE, out, n * STRIDE, STRIDE);
        }
    }

    /** The spine's twist toward the aim: the wrapped difference aim - pelvis, clamped to +-TWIST_MAX. */
    public static float twist(float aimYaw, float pelvisYaw) {
        float d = SoldierBlend.wrap(aimYaw - pelvisYaw);
        return Math.max(-TWIST_MAX, Math.min(TWIST_MAX, d));
    }

    /**
     * Applies the twist and the kick (0..1) to the merged frame. Minecraft yaw grows clockwise seen from above; the model's Y
     * rotation the other way, so the spine turns by -twist.
     */
    public static void apply(float[] out, int spine, int torso, float twist, float kick) {
        if (spine >= 0) {
            out[spine * STRIDE + 4] += -twist;
            out[spine * STRIDE + 3] += kick * KICK_SPINE;
        }
        if (torso >= 0) out[torso * STRIDE + 3] += kick * KICK_TORSO;
    }

    /** The pelvis' target yaw: the aim while the upper layer aims or reloads, else the body's. */
    public static float pelvisTarget(boolean upperAims, float aimYaw, float bodyYaw) {
        return upperAims ? aimYaw : bodyYaw;
    }

    /**
     * A layer's blend: for the nodes of this layer (isUpper[n] == upper), out = from + (cur - from) * w, rotations the short way;
     * from null or w >= 1: cur as it is. Other nodes untouched.
     */
    public static void blend(float[] from, float[] cur, float w, boolean[] isUpper, boolean upper, float[] out) {
        for (int n = 0; n < isUpper.length; n++) {
            if (isUpper[n] != upper) continue;
            int o = n * STRIDE;
            for (int k = 0; k < STRIDE; k++) {
                float c = cur[o + k];
                if (from == null || w >= 1) { out[o + k] = c; continue; }
                float f = from[o + k];
                out[o + k] = k >= 3 && k < 6 ? f + SoldierBlend.wrap(c - f) * w : f + (c - f) * w;
            }
        }
    }
}
