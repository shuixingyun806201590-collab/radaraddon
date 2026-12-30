package com.yourname.radaraddon.campaign.soldier;

import java.util.Arrays;

/** Final local transforms, measured in blocks, degrees and entity ticks. Scale belongs to mesh visibility. */
public final class SoldierInertialBlend {
    public static final boolean ENABLED = !"false".equalsIgnoreCase(
            System.getProperty("radaraddon.soldier.inertial", "true"));
    // (1 + x) exp(-x) = 0.5 for a critically damped step starting at rest.
    private static final float[] OMEGA = {1.678347f / 2.2f, 1.678347f / 2.8f, 1.678347f / 3.6f};
    private final float[] prevDrawn, prevVel, off, offVel, raw;
    private final byte[] group;
    private final float[] decay = new float[3];
    private int pose, lower, upper, action;
    private boolean ready;

    public SoldierInertialBlend(int count, int pelvis, int[] bones, int leftForearm, int rightForearm) {
        prevDrawn = new float[count * 6];
        prevVel = new float[count * 6];
        off = new float[count * 6];
        offVel = new float[count * 6];
        raw = new float[count * 6];
        group = new byte[count];
        Arrays.fill(group, (byte)1);
        if (pelvis >= 0) group[pelvis] = 0;
        for (int i = 4; i <= 6; i++) if (bones[i] >= 0) group[bones[i]] = 2;
        if (leftForearm >= 0) group[leftForearm] = 2;
        if (rightForearm >= 0) group[rightForearm] = 2;
    }

    private static float wrap(float degrees) {
        degrees %= 360f;
        if (degrees >= 180f) degrees -= 360f;
        if (degrees < -180f) degrees += 360f;
        return degrees;
    }

    public void apply(float[] frame, float dt, int want, int low, int high, int actionKey) {
        if (!ENABLED) return;
        if (ready && dt == 0) {
            // A second pass at the same time must not integrate the spring a second time.
            for (int node = 0; node < group.length; node++)
                System.arraycopy(prevDrawn, node * 6, frame, node * 9, 6);
            return;
        }
        boolean cut = want != pose || low != lower || high != upper || actionKey != action;
        pose = want;
        lower = low;
        upper = high;
        action = actionKey;
        if (!ready || !(dt > 0 && dt <= 4)) {
            ready = true;
            Arrays.fill(prevVel, 0);
            Arrays.fill(off, 0);
            Arrays.fill(offVel, 0);
            for (int node = 0; node < group.length; node++) {
                System.arraycopy(frame, node * 9, prevDrawn, node * 6, 6);
                System.arraycopy(frame, node * 9, raw, node * 6, 6);
            }
            return;
        }

        for (int i = 0; i < decay.length; i++) decay[i] = (float)Math.exp(-OMEGA[i] * dt);
        for (int node = 0; node < group.length; node++) {
            int k = node * 6, base = node * 9;
            float omega = OMEGA[group[node]], e = decay[group[node]];
            // Compare against the prior unfiltered sample. A decaying offset is not another discontinuity.
            float dx = frame[base] - raw[k], dy = frame[base+1] - raw[k+1], dz = frame[base+2] - raw[k+2];
            boolean jump = cut || dx*dx + dy*dy + dz*dz > .035f * .035f;
            for (int a = 3; !jump && a < 6; a++)
                jump = Math.abs(wrap(frame[base+a] - raw[k+a])) > 12f;

            for (int a = 0; a < 6; a++) {
                int i = k + a;
                boolean angle = a >= 3;
                float target = frame[base+a];
                float x = off[i], v = offVel[i];
                if (jump) {
                    x = prevDrawn[i] - target;
                    if (angle) x = wrap(x);
                    v = prevVel[i];
                }
                float b = v + omega * x;
                float residual = (x + b * dt) * e;
                float speed = (v - omega * b * dt) * e;
                if (Math.abs(residual) + Math.abs(speed) < .00001f) residual = speed = 0;
                float drawn = target + residual;
                float delta = drawn - prevDrawn[i];
                float limit = angle ? 18f : .085f;
                // Use the analytic derivative during repeated steps, even at high render rates.
                float velocity = jump ? speed : (angle ? wrap(delta) : delta) / dt;
                prevVel[i] = Math.max(-limit, Math.min(limit, velocity));
                off[i] = residual;
                offVel[i] = speed;
                raw[i] = target;
                frame[base+a] = prevDrawn[i] = drawn;
            }
        }
    }
}
