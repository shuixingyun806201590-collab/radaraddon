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
    /** Recoil at full kick (degrees): spine, chest; SOLDIER-ANIM-P: the chest (with the weapon and both arms under it) back (blocks). */
    public static final float KICK_SPINE = 4, KICK_TORSO = 6, KICK_BACK = 0.06f;
    /**
     * SOLDIER-ANIM-P (card 3.3): easing curves. OUT_QUAD / IN_OUT_QUAD on t in 0..1; MOUNT on clip ticks: 0..MOUNT_PEAK_T rises
     * to MOUNT_PEAK (out-quad shape), then to MOUNT_END back to 1 (in-out-quad), 1 after - the raise overshoots and settles.
     */
    public static final int OUT_QUAD = 0, IN_OUT_QUAD = 1, MOUNT = 2;
    public static final float MOUNT_PEAK = 1.08f, MOUNT_PEAK_T = 5, MOUNT_END = 7;

    private SoldierRig() {}

    public static float ease(int kind, float t) {
        switch (kind) {
            case OUT_QUAD: { float x = clamp01(t); return 1 - (1 - x) * (1 - x); }
            case IN_OUT_QUAD: { float x = clamp01(t); return x < 0.5f ? 2 * x * x : 1 - 2 * (1 - x) * (1 - x); }
            default: {
                if (t <= 0) return 0;
                if (t < MOUNT_PEAK_T) { float x = t / MOUNT_PEAK_T; return MOUNT_PEAK * (1 - (1 - x) * (1 - x)); }
                if (t < MOUNT_END) return MOUNT_PEAK - (MOUNT_PEAK - 1) * ease(IN_OUT_QUAD, (t - MOUNT_PEAK_T) / (MOUNT_END - MOUNT_PEAK_T));
                return 1;
            }
        }
    }

    private static float clamp01(float t) {
        return t < 0 ? 0 : t > 1 ? 1 : t;
    }

    /** SOLDIER-ANIM-P: the spine leans sideways by deg (model Rz; the caller gives the sign of the side). */
    public static void lean(float[] out, int spine, float deg) {
        if (spine >= 0) out[spine * STRIDE + 5] += deg;
    }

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
        if (torso >= 0) out[torso * STRIDE + 2] += kick * KICK_BACK;   // SOLDIER-ANIM-P: back (+z: the art faces -z), weapon and arms with it
    }

    /**
     * SOLDIER-ANIM-P: turns the legs by legYaw (Minecraft degrees, + right) at the pelvis node and gives the spine the exact
     * opposite turn, so everything from the spine up is drawn where it was (its lean, twist and kick included): the spine's
     * rotation R (SamNode order Rz * Ry * Rx) becomes Ry(+legYaw) * R, undoing the pelvis' model turn Ry(-legYaw) (model Y turns the other way
     * from Minecraft yaw: the pelvis gets -legYaw), decomposed back to Z-Y-X.
     */
    public static void turnLegs(float[] out, int pelvis, int spine, float legYaw) {
        if (pelvis < 0 || spine < 0 || legYaw == 0) return;
        out[pelvis * STRIDE + 4] += -legYaw;
        int o = spine * STRIDE;
        double[][] r = mul(rotY(legYaw), mul(rotZ(out[o + 5]), mul(rotY(out[o + 4]), rotX(out[o + 3]))));
        double y = Math.asin(Math.max(-1, Math.min(1, -r[2][0])));
        double x, z;
        if (Math.abs(Math.cos(y)) > 1e-6) { x = Math.atan2(r[2][1], r[2][2]); z = Math.atan2(r[1][0], r[0][0]); }
        else {   // gimbal lock (y = +-90): keep z, solve x
            z = Math.toRadians(out[o + 5]);
            x = y > 0 ? z + Math.atan2(r[0][1], r[1][1]) : -z + Math.atan2(-r[0][1], r[1][1]);
        }
        out[o + 3] = (float) Math.toDegrees(x);
        out[o + 4] = (float) Math.toDegrees(y);
        out[o + 5] = (float) Math.toDegrees(z);
    }

    public static double[][] rotX(double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new double[][]{{1, 0, 0}, {0, c, -s}, {0, s, c}}; }
    public static double[][] rotY(double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new double[][]{{c, 0, s}, {0, 1, 0}, {-s, 0, c}}; }
    public static double[][] rotZ(double deg) { double c = Math.cos(Math.toRadians(deg)), s = Math.sin(Math.toRadians(deg)); return new double[][]{{c, -s, 0}, {s, c, 0}, {0, 0, 1}}; }

    public static double[][] mul(double[][] a, double[][] b) {
        double[][] m = new double[3][3];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) for (int k = 0; k < 3; k++) m[i][j] += a[i][k] * b[k][j];
        return m;
    }

    /** SOLDIER-ANIM2 (card 3.2, review P1): blend length bounds (ticks) and the turn per tick the formula aims under. */
    public static final int BLEND_MIN = 4, BLEND_MAX = 8, BLEND_CAP = 10;

    /**
     * SOLDIER-ANIM2 (card 3.2): a layer's blend length from the largest turn between from and to over its nodes (rotation
     * matrices of rest + values: rests 3 floats a node), T = clamp(ceil(1.5 * d / 30), 4, 8). from null: BLEND_MIN.
     */
    public static int blendTicks(float[] from, float[] to, boolean[] isUpper, boolean upper, float[] rests) {
        if (from == null || rests == null) return BLEND_MIN;
        double d = 0;
        for (int n = 0; n < isUpper.length; n++) {
            if (isUpper[n] != upper) continue;
            int o = n * STRIDE, q = n * 3;
            double[][] a = mul(rotZ(rests[q + 2] + from[o + 5]), mul(rotY(rests[q + 1] + from[o + 4]), rotX(rests[q] + from[o + 3])));
            double[][] b = mul(rotZ(rests[q + 2] + to[o + 5]), mul(rotY(rests[q + 1] + to[o + 4]), rotX(rests[q] + to[o + 3])));
            double tr = 0;
            for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) tr += a[j][i] * b[j][i];
            d = Math.max(d, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (tr - 1) / 2)))));
        }
        return Math.max(BLEND_MIN, Math.min(BLEND_MAX, (int) Math.ceil(1.5 * d / 30.0 - 1e-9)));
    }

    /** SOLDIER-ANIM2: the blend's smoothstep (SoldierBlend.weight's shape) stretched over T ticks. */
    public static float weight(float since, int ticks) {
        if (!(since > 0)) return 0;
        if (since >= ticks) return 1;
        float u = since / ticks;
        return u * u * (3 - 2 * u);
    }

    /**
     * SOLDIER-ANIM2 (card 3.4): how flat the rig lies, 0..1, toward the pose's (PRONE / DOWNED) over FLAT_DOWN, back up over
     * FLAT_UP; a first frame takes it as it is. Not the old path's drawFlat (that one depends on the old art).
     */
    public static float flatStep(float prev, int pose, float dt, boolean first) {
        boolean on = SoldierPose.flat(pose);
        if (first) return on ? 1f : 0f;
        return SoldierBlend.amount(prev, on, dt, SoldierBlend.FLAT_DOWN, SoldierBlend.FLAT_UP);
    }

    /** SOLDIER-ANIM2 (card 3.4): twist and lean scaled by (1 - flat), no kick while flat or dead: {twist, lean, kick}. */
    public static float[] extras(float twist, float lean, float kick, float flat, boolean dead) {
        float up = 1f - Math.max(0f, Math.min(1f, flat));
        return new float[]{twist * up, lean * up, flat > 0 || dead ? 0f : kick};
    }

    /** The pelvis' target yaw: the aim while the upper layer aims or reloads, else the body's. */
    public static float pelvisTarget(boolean upperAims, float aimYaw, float bodyYaw) {
        return upperAims ? aimYaw : bodyYaw;
    }

    /**
     * A layer's blend: for the nodes of this layer (isUpper[n] == upper), out = from + (cur - from) * w, rotations the short way;
     * from null or w == 1: cur as it is; SOLDIER-ANIM-P: w > 1 carries on past cur (the raise's overshoot). Other nodes untouched.
     */
    public static void blend(float[] from, float[] cur, float w, boolean[] isUpper, boolean upper, float[] out) {
        for (int n = 0; n < isUpper.length; n++) {
            if (isUpper[n] != upper) continue;
            int o = n * STRIDE;
            for (int k = 0; k < STRIDE; k++) {
                float c = cur[o + k];
                if (from == null || w == 1) { out[o + k] = c; continue; }
                float f = from[o + k];
                out[o + k] = k >= 3 && k < 6 ? f + SoldierBlend.wrap(c - f) * w : f + (c - f) * w;
            }
        }
    }
}
