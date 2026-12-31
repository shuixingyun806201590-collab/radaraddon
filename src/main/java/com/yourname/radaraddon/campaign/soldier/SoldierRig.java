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
    private static final float SPINE_LIMIT = 75;
    private static final float[] ZERO_REST = new float[3];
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

    /**
     * Follow the shortest arc at most 30 degrees a tick. The bounded -60 to +60 sweep still goes through zero.
     */
    public static float approachTwist(float current, float target, float dt) {
        if (!(dt > 0)) return current;
        float step = Math.max(-SoldierBlend.YAW_MAX * dt, Math.min(SoldierBlend.YAW_MAX * dt, SoldierBlend.wrap(target - current)));
        return current + step;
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

    private static float limitSpine(float yaw) {
        return Math.max(-SPINE_LIMIT, Math.min(SPINE_LIMIT, yaw));
    }

    public static void turnLegs(float[] out, int pelvis, int spine, float legYaw) {
        turnLegs(out, pelvis, spine, legYaw, new double[4]);
    }

    /** Constrain the paired pelvis and spine rotations together to keep the world aim and avoid the Y singularity. */
    public static void turnLegs(float[] out, int pelvis, int spine, float legYaw, double[] scratch) {
        if (pelvis < 0 || spine < 0) return;
        int o = spine * STRIDE;
        float yaw = limitSpine(SoldierBlend.wrap(out[o + 4]));
        out[o + 4] = yaw;
        float turn = limitSpine(yaw + SoldierBlend.wrap(legYaw)) - yaw;
        if (turn == 0) return;
        out[pelvis * STRIDE + 4] -= turn;

        // Both nodes have zero bind rotation. Pre-multiply by Ry(turn) to cancel the parent turn.
        quat(ZERO_REST, 0, out, o, scratch);
        double a = Math.toRadians(turn) * .5, c = Math.cos(a), s = Math.sin(a);
        double w = scratch[0], x = scratch[1], y = scratch[2], z = scratch[3];
        scratch[0] = c * w - s * y;
        scratch[1] = c * x + s * z;
        scratch[2] = c * y + s * w;
        scratch[3] = c * z - s * x;
        eulerNear(scratch, ZERO_REST, 0, out, o, scratch);
        out[o + 3] = (float) scratch[0];
        out[o + 4] = limitSpine((float) scratch[1]);
        out[o + 5] = (float) scratch[2];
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

    /** SOLDIER-ANIM2 (card r8): the added turn a blend may give a node, degrees a tick (the MOUNT / OUT_QUAD curves: CURVE_LIMIT). */
    public static final float SLEW_LIMIT = 30, CURVE_LIMIT = 32;
    /** A blend ends at full weight once every node is this close to the target (degrees), or this many ticks past its length. */
    public static final float SLEW_DONE = 0.5f, SLEW_TICKS = 10;

    /**
     * SOLDIER-ANIM2 (card r8): during a layer's blend each of its nodes turns (from what was drawn last) at most the target's own
     * turn this frame plus maxAdd * dt (rotation-matrix angles; rests 3 floats a node): a longer step is cut short along the
     * shortest arc (quaternion slerp, written back as the Z-Y-X angles nearest the uncut ones; positions by the same share). If the
     * written angles still turn too far (numerics near the gimbal lock) the share is halved until they do, at worst the last
     * frame is kept. So a chain of blends (one starting from another's middle, the target running on) never jumps. out is changed
     * in place; returns the largest turn left between out and the target (degrees) - the blend ends once it is small.
     */
    public static float slew(float[] last, float[] out, float[] refNow, float[] refPrev, boolean[] isUpper, boolean upper, float[] rests,
                             float dt, float maxAdd) {
        float left = 0;
        for (int n = 0; n < isUpper.length; n++) {
            if (isUpper[n] != upper) continue;
            int o = n * STRIDE, q = n * 3;
            double allowed = nodeAngle(refPrev, refNow, n, rests) + maxAdd * Math.max(0f, dt);
            double act = nodeAngle(last, out, n, rests);
            if (act > allowed + 1e-4) {
                float[] want = java.util.Arrays.copyOfRange(out, o, o + STRIDE);
                double[] qa = quat(rests, q, last, o), qb = quat(rests, q, want, 0);
                double f = allowed / act;
                boolean ok = false;
                for (int i = 0; i < 12 && !ok; i++, f *= 0.5) {
                    double[] e = eulerNear(slerp(qa, qb, f), rests, q, want);
                    for (int k = 0; k < 3; k++) {
                        out[o + k] = (float) (last[o + k] + (want[k] - last[o + k]) * f);
                        out[o + 3 + k] = (float) e[k];
                        out[o + 6 + k] = (float) (last[o + 6 + k] + (want[6 + k] - last[o + 6 + k]) * f);
                    }
                    ok = nodeAngle(last, out, n, rests) <= allowed + 1e-3;
                }
                if (!ok) System.arraycopy(last, o, out, o, STRIDE);
            }
            left = (float) Math.max(left, nodeAngle(out, refNow, n, rests));
        }
        return left;
    }

    /**
     * SOLDIER-ANIM2 (review S2): the rig did not draw the frame before this one (drawnAge is the age it last drew at; a second pass in
     * the same frame - shadows - has drawnAge == age): its state is stale and the frame is drawn as a first one. Float ages: 0.02.
     */
    public static boolean resumed(float drawnAge, float age, float dt) {
        return Float.isNaN(drawnAge) || Math.abs(drawnAge - (age - dt)) > 0.02f && Math.abs(drawnAge - age) > 0.02f;
    }

    /** SOLDIER-ANIM2 (review S4): an upper blend's nominal length - the MOUNT / OUT_QUAD curve's own, else its blend length. */
    public static float upperSpan(int curve, int blendTicks) {
        return Math.max(curve == MOUNT ? MOUNT_END : curve == OUT_QUAD ? SoldierPeekView.LEAN_IN : 0, blendTicks);
    }

    /**
     * SOLDIER-ANIM2 (r8): the slew's reference for a blend whose source plays on (SoldierRigPlan.liveSource) - both clips mixed at
     * this frame's weight, now and the frame before; the turn the two clips make by themselves is not added, only the weight's
     * change is. outNow / outPrev get the layer's nodes.
     */
    public static void liveRef(float[] from, float[] fromPrev, float[] cur, float[] curPrev, float w, boolean[] isUpper, boolean upper,
                               float[] outNow, float[] outPrev) {
        blend(from, cur, w, isUpper, upper, outNow);
        blend(fromPrev, curPrev, w, isUpper, upper, outPrev);
    }

    /** Unit quaternion (w, x, y, z) of node n's rotation Rz * Ry * Rx (rest + values at v[o + 3..5]). */
    static double[] quat(float[] rests, int q, float[] v, int o) {
        double[] result = new double[4];
        quat(rests, q, v, o, result);
        return result;
    }

    private static void quat(float[] rests, int q, float[] v, int o, double[] result) {
        double x = Math.toRadians(rests[q] + v[o + 3]) / 2, y = Math.toRadians(rests[q + 1] + v[o + 4]) / 2, z = Math.toRadians(rests[q + 2] + v[o + 5]) / 2;
        double cx = Math.cos(x), sx = Math.sin(x), cy = Math.cos(y), sy = Math.sin(y), cz = Math.cos(z), sz = Math.sin(z);
        // qz * qy * qx
        result[0] = cz * cy * cx + sz * sy * sx;
        result[1] = cz * cy * sx - sz * sy * cx;
        result[2] = cz * sy * cx + sz * cy * sx;
        result[3] = sz * cy * cx - cz * sy * sx;
    }

    static double[] slerp(double[] a, double[] b, double t) {
        double d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
        double[] bb = b.clone();
        if (d < 0) { d = -d; for (int i = 0; i < 4; i++) bb[i] = -bb[i]; }
        double wa, wb;
        if (d > 0.9995) { wa = 1 - t; wb = t; }
        else { double th = Math.acos(d), s = Math.sin(th); wa = Math.sin((1 - t) * th) / s; wb = Math.sin(t * th) / s; }
        double[] r = new double[4];
        double len = 0;
        for (int i = 0; i < 4; i++) { r[i] = wa * a[i] + wb * bb[i]; len += r[i] * r[i]; }
        len = Math.sqrt(len);
        for (int i = 0; i < 4; i++) r[i] /= len;
        return r;
    }

    /** The node's values (degrees, rest taken off) for quaternion r: of the two Z-Y-X solutions the one nearest near[3..5]. */
    static double[] eulerNear(double[] r, float[] rests, int q, float[] near) {
        double[] angles = new double[3];
        eulerNear(r, rests, q, near, 0, angles);
        return angles;
    }

    /** Reuse the quaternion storage for the three nearest angles without allocating in the leg pass. */
    private static void eulerNear(double[] r, float[] rests, int q, float[] near, int o, double[] angles) {
        double w = r[0], x = r[1], y = r[2], z = r[3];
        double r20 = 2 * (x * z - w * y), r21 = 2 * (y * z + w * x), r22 = 1 - 2 * (x * x + y * y), r10 = 2 * (x * y + w * z), r00 = 1 - 2 * (y * y + z * z);
        double r01 = 2 * (x * y - w * z), r11 = 1 - 2 * (x * x + z * z);
        double ay = Math.asin(Math.max(-1, Math.min(1, -r20))), ax, az;
        double nx = rests[q] + near[o + 3], ny = rests[q + 1] + near[o + 4], nz = rests[q + 2] + near[o + 5];
        if (Math.abs(Math.cos(ay)) < 1e-6) {
            az = Math.toRadians(nz);
            ax = ay > 0 ? az + Math.atan2(r01, r11) : -az + Math.atan2(-r01, r11);
        } else { ax = Math.atan2(r21, r22); az = Math.atan2(r10, r00); }
        double dx = Math.toDegrees(ax) - nx, dy = Math.toDegrees(ay) - ny, dz = Math.toDegrees(az) - nz;
        float x1 = SoldierBlend.wrap((float) dx), y1 = SoldierBlend.wrap((float) dy), z1 = SoldierBlend.wrap((float) dz);
        float x2 = SoldierBlend.wrap((float) (dx + 180)), y2 = SoldierBlend.wrap((float) (180 - Math.toDegrees(ay) - ny)),
                z2 = SoldierBlend.wrap((float) (dz + 180));
        boolean first = Math.abs(x1) + Math.abs(y1) + Math.abs(z1) <= Math.abs(x2) + Math.abs(y2) + Math.abs(z2);
        angles[0] = near[o + 3] + (first ? x1 : x2);
        angles[1] = near[o + 4] + (first ? y1 : y2);
        angles[2] = near[o + 5] + (first ? z1 : z2);
    }

    /** The angle (degrees) between node n's rotations in two frames (rest + values). */
    public static double nodeAngle(float[] a, float[] b, int n, float[] rests) {
        int o = n * STRIDE, q = n * 3;
        double[][] ra = mul(rotZ(rests[q + 2] + a[o + 5]), mul(rotY(rests[q + 1] + a[o + 4]), rotX(rests[q] + a[o + 3])));
        double[][] rb = mul(rotZ(rests[q + 2] + b[o + 5]), mul(rotY(rests[q + 1] + b[o + 4]), rotX(rests[q] + b[o + 3])));
        double tr = 0;
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) tr += ra[j][i] * rb[j][i];
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (tr - 1) / 2))));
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
