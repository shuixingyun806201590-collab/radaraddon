package com.yourname.radaraddon.limb;

/**
 * Transient intent only. The controller owns task transitions, the final joint solver owns
 * speed, limits and clearance. Reads the measured servo pose, never the previous IK request.
 */
class LimbInstinctMotion {
    static final double FOLLOW_DEGREES = 7.0, DRAW_BACK = 0.55;
    static final int FOLLOW_TICKS = 6;
    private static final int NO_TARGET = Integer.MIN_VALUE;
    private int focus = NO_TARGET;
    private long reactAt, lastLook = Long.MIN_VALUE;
    private double attention, lastSide;
    private float breath;
    private boolean charging;
    private long impactAt = Long.MIN_VALUE, measuredAt = Long.MIN_VALUE;
    private double[] previous, motion, contact;
    private int axis = -1;
    private double over;

    // The first two responders take different beats. A missed tick means the arm
    // was doing something else, so it must notice its surroundings anew.
    boolean notice(int entity, int slot, int seed, long now) {
        if (lastLook != now - 1 || entity != focus) {
            focus = entity;
            attention = lastSide = 0;
            reactAt = now + (slot == 0 ? 4 : 7) + Math.floorMod(seed, slot == 0 ? 3 : 4);
        }
        lastLook = now;
        if (slot < 0 || now < reactAt) {
            breath = 0;
            return false;
        }
        attention = Math.min(1.0, attention + 0.16);
        breath = (float) (attention * (0.06 + 0.04 * Math.sin((now - reactAt) * 0.32)));
        return true;
    }

    void ignore() {
        lastLook = Long.MIN_VALUE;
        breath = 0;
    }

    float breath() {
        return breath;
    }

    /** A glance, not an aim command. Bias the final links in the installation frame. */
    void glance(int facing, double mountDegrees, int[][] hinges, double[] desired, double dx, double dy, double dz) {
        double forward = switch (facing) {case 0 -> dz; case 1 -> -dx; case 2 -> -dz; default -> dx;};
        double right = switch (facing) {case 0 -> -dx; case 1 -> -dz; case 2 -> dx; default -> dz;};
        double yaw = Math.toDegrees(Math.atan2(right, forward)) - mountDegrees;
        yaw -= 360 * Math.floor((yaw + 180) / 360);
        // A subject crossing directly behind the mount must not flip the glance
        // through the entire yaw range on consecutive ticks.
        if (Math.abs(yaw) > 160 && lastSide != 0) yaw = Math.copySign(Math.abs(yaw), lastSide);
        if (Math.abs(dx) + Math.abs(dz) < 0.08) yaw = 0;
        lastSide = yaw;
        double pitch = Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        int n = hinges.length, count = Math.min(3, n);
        double shift = attention / count;
        double side = LimbKinematics.clamp(yaw, 30) * shift;
        double up = LimbKinematics.clamp(pitch, 18) * shift;
        for (int j = n - count; j < n; j++) {
            desired[2 * j] = LimbKinematics.clamp(desired[2 * j] + up,
                    LimbKinematics.pitchMin(hinges[j]), LimbKinematics.pitchMax(hinges[j]));
            desired[2 * j + 1] = LimbKinematics.clamp(desired[2 * j + 1] + side, LimbKinematics.YAW_MAX);
        }
    }

    static int windupTicks(int seed) {
        return 3 + Math.floorMod(seed, 3);
    }

    boolean anticipate(int strikeTick) {
        charging = strikeTick <= 0;
        return charging;
    }

    boolean charging() {
        return charging;
    }

    void impact(long now) {
        impactAt = now;
    }

    boolean rebounding() {
        return impactAt != Long.MIN_VALUE;
    }

    void cancel() {
        ignore();
        charging = false;
        impactAt = Long.MIN_VALUE;
    }

    /** Apply to an ephemeral copy of the IK request. Never feed this offset back into IK. */
    void pose(double[] measured, double[] desired, long now) {
        int n = measured.length;
        if (previous == null || previous.length != n || measuredAt != now - 1) {
            if (previous == null || previous.length != n) {
                previous = new double[n];
                motion = new double[n];
                contact = new double[n];
            }
            System.arraycopy(measured, 0, previous, 0, n);
            java.util.Arrays.fill(motion, 0);
            measuredAt = now;
            impactAt = Long.MIN_VALUE;
            return;
        }
        measuredAt = now;
        for (int i = 0; i < n; i++) {
            motion[i] = 0.65 * (measured[i] - previous[i]) + 0.35 * motion[i];
            previous[i] = measured[i];
        }
        if (!rebounding()) return;
        long t = now - impactAt;
        if (t == 0) {
            // Prefer one distal axis: adding 7 degrees to every joint would
            // throw a long arm across the room. Don't invent motion on a blocked tip.
            double peak = 0.15;
            axis = -1;
            for (int i = n - 1; i >= 0; i--) {
                double score = Math.abs(motion[i]) * (i >= n - 4 ? 1 : 0.25);
                if (score > peak) {
                    axis = i;
                    peak = score;
                }
            }
            if (axis >= 0) {
                over = Math.copySign(FOLLOW_DEGREES, motion[axis]);
                System.arraycopy(measured, 0, contact, 0, n);
            }
        }
        if (axis < 0 || t < 0 || t >= FOLLOW_TICKS) {
            impactAt = Long.MIN_VALUE;
            return;
        }
        double mix = t <= 3 ? 1.0 : (FOLLOW_TICKS - t) / 3.0;
        for (int i = 0; i < n; i++) desired[i] += (contact[i] - desired[i]) * mix;
        double pulse = t <= 2 ? 1.0 : t == 3 ? 0.28 : t == 4 ? -0.12 : 0.0;
        desired[axis] += over * pulse;
    }
}
