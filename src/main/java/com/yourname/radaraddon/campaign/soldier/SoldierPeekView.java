package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM-P (card 3.3-1): what the client tells of a rifleman's peek from what it already has (no packet): a peek starts when
 * the soldier moves sideways (in the pelvis frame) under the AIM pose - within WINDOW ticks of the pose turning AIM, or later on
 * when it was already aiming (a first peek from holding an angle: no new raise); it ends when the pose leaves AIM (CROUCH: the
 * way back). Counts peeks to the same side in a row (stand / kneel take turns). The spine's lean: toward the side, up to LEAN_MAX
 * over LEAN_IN ticks from the start, down to LEAN_AT once the sideways motion stops (over LEAN_IN), and back to 0 over LEAN_IN
 * from where it was when the way back starts (out-quad). Positive side: to the soldier's right. Pure Java, top-level.
 */
public final class SoldierPeekView {
    public static final float WINDOW = 4, LEAN_IN = 3, LEAN_MAX = 12, LEAN_AT = 4;
    /**
     * Review S1: a step long after the aim began (a peek from holding an angle) counts only after SUSTAIN ticks of it (a knock-back
     * in a fire fight is not a peek); the same-side count starts again after FORGET ticks without a peek.
     */
    public static final float SUSTAIN = 2, FORGET = 200;
    /** Sideways motion counted as stepping (blocks a tick, pelvis frame). */
    public static final double SIDE_MOVE = 0.02;
    public boolean peek;
    public int side, count;
    public float startAge = Float.NaN, stopAge = Float.NaN, returnAge = Float.NaN, leanFrom;
    private int lastPose = -1;
    private float aimAge = Float.NaN, stepAge = Float.NaN;
    private int stepSide;

    /** One frame: the server pose, the clock (ticks), the sideways motion this frame (blocks a tick, + right). */
    public void frame(int pose, float age, double lateral) {
        if (pose != lastPose) {
            if (pose == SoldierPose.AIM) aimAge = age;
            if (peek && pose != SoldierPose.AIM) { leanFrom = lean(age); peek = false; returnAge = age; }
            lastPose = pose;
        }
        int dir = Math.abs(lateral) > SIDE_MOVE ? (lateral > 0 ? 1 : -1) : 0;
        if (dir == 0 || dir != stepSide) { stepSide = dir; stepAge = age; }
        boolean fresh = age - aimAge <= WINDOW, sustained = dir != 0 && age - stepAge >= SUSTAIN;
        if (pose == SoldierPose.AIM && !peek && dir != 0 && (fresh || sustained)) {
            int s = dir;
            if (!Float.isNaN(returnAge) && age - returnAge > FORGET) count = 0;
            count = s == side && count > 0 ? count + 1 : 1;
            side = s;
            peek = true;
            startAge = age;
            stopAge = Float.NaN;
            returnAge = Float.NaN;
        }
        if (peek && Float.isNaN(stopAge) && age - startAge >= LEAN_IN && Math.abs(lateral) <= SIDE_MOVE) stopAge = age;
    }

    /** True when the AIM pose began at most WINDOW ticks before this peek started (it raised the weapon for it). */
    public boolean raisedForIt() {
        return peek && startAge - aimAge <= WINDOW;
    }

    /** The spine's lean (degrees, + toward the peek side) at this clock. */
    public float lean(float age) {
        if (peek) {
            float t = age - startAge;
            float in = LEAN_MAX * SoldierRig.ease(SoldierRig.OUT_QUAD, t / LEAN_IN);
            if (Float.isNaN(stopAge)) return in;
            return LEAN_MAX - (LEAN_MAX - LEAN_AT) * SoldierRig.ease(SoldierRig.OUT_QUAD, (age - stopAge) / LEAN_IN);
        }
        if (Float.isNaN(returnAge)) return 0;
        return leanFrom * (1 - SoldierRig.ease(SoldierRig.OUT_QUAD, (age - returnAge) / LEAN_IN));
    }
}
