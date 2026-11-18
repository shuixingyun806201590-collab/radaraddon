package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-ANIM client draw state of one soldier for the layered rig (render thread; plain fields, made on first use): the gait
 * (kind, clip, phase, last drawn position), the pelvis yaw drawn, each layer's clip and its blend (snapshot and start), the
 * frame last drawn (9 floats a node), and the scratch arrays. Top-level (project rule).
 */
public final class SoldierRigState {
    public int gaitKind = SoldierGait.FORWARD, gaitClip = SoldierGait.CLIP_FORWARD;
    public double phase, lastX = Double.NaN, lastZ;
    public float pelvisYaw = Float.NaN;
    public int lowerClip = SoldierRigPlan.NONE, upperClip = SoldierRigPlan.NONE;
    public float[] lowerFrom, upperFrom, last, lower, upper, frame;
    public float lowerAt, upperAt;
    public boolean[] isUpper;
    public int spine = -1, torso = -1, pelvis = -1;
    /** SOLDIER-ANIM-P: the legs' turn toward the movement (Minecraft degrees, + right; SoldierGait.legOffset). */
    public float legOffset;
    /** SOLDIER-ANIM-P: the peek as the client tells it; the upper layer's blend curve (-1: the 4-tick default, else SoldierRig.ease kind). */
    public final SoldierPeekView peek = new SoldierPeekView();
    public int upperCurve = -1;
    /** SOLDIER-ANIM-P harness read-back: the upper layer's weight and the spine's lean drawn last (degrees, signed). */
    public float lastUpperW = 1, lastLean;
    /** The last frame's own step in a peek (a same-frame second pass keeps it). */
    public boolean stepping;
    /** Harness read-back: the lower clip's tick drawn last (foot slip from the clip data). */
    public float lastLowerTick;
}
