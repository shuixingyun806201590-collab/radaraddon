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
    public final int[] proneNodes = new int[8];
    public int spine = -1, torso = -1, pelvis = -1;
    /** SOLDIER-ANIM-P: the legs' turn toward the movement (Minecraft degrees, + right; SoldierGait.legOffset). */
    public float legOffset;
    public final double[] turnScratch = new double[4];
    /** SOLDIER-ANIM-P: the peek as the client tells it; the upper layer's blend curve (-1: the 4-tick default, else SoldierRig.ease kind). */
    public final SoldierPeekView peek = new SoldierPeekView();
    public int upperCurve = -1;
    /** SOLDIER-ANIM-P harness read-back: the upper layer's weight and the spine's lean drawn last (degrees, signed). */
    public float lastUpperW = 1, lastLean;
    /** The last frame's own step in a peek (a same-frame second pass keeps it). */
    public boolean stepping, groundStep;
    /** Harness read-back: the lower clip's tick drawn last (foot slip from the clip data). */
    public float lastLowerTick;
    /**
     * SOLDIER-ANIM2: the kind these arrays were made for; each node's rest rotation (blend lengths); the stance carried across
     * signs / throws / aim-reload (SoldierRigPlan.stance) and the pose change it was taken at; how flat the rig lies; each layer's
     * blend length; harness read-back: upper clip tick, twist / lean / kick as drawn, the age last drawn by the rig.
     */
    public int kind = -1;
    /** SOLDIER-ANIM2: the legs' world yaw (legOffset = it against the pelvis, within +-55). */
    public float legYaw = Float.NaN;
    /** SOLDIER-ANIM2 (card r8): each layer's target as sampled the frame before (the slew limit's reference motion). */
    public float[] lowerPrev, upperPrev;
    /** SOLDIER-ANIM2: blends ended by the time limit (harness read-back; card r8: 0 expected); the twist drawn (review r8 S3). */
    public int slewTimeouts;
    /**
     * SOLDIER-ANIM2 (r8, battle2: a stop / switch at running speed slid the planted foot by the body's travel over the blend): the
     * lower blend's source clip kept playing (-1: the source is the frozen frame - not a loop, or a blend begun inside another) and
     * its phase, advanced by the body's own movement as the target's is.
     */
    public int lowerFromClip = -1;
    public double lowerFromPhase;
    /** r8: the live source as sampled the frame before; the slew's reference pair (both clips at this frame's weight). */
    public float[] lowerFromPrev, refNow, refPrev;
    /** Harness read-back: the live source drawn this frame (-1 none), its tick, the lower layer's weight. */
    public int lastFromClip = -1;
    /** r8: the age a standing / kneeling lower clip began to be wanted while a loop was drawn (SoldierRigPlan.settle). */
    public float staticSince = Float.NaN;
    public float lastFromTick, lastLowerW = 1;
    public float twist = Float.NaN;
    public float[] rests;
    public int carried = SoldierPose.HOLD;
    public int stanceChanged = Integer.MIN_VALUE;
    public float flat, kneeWeight, strideWeight, restWeight, landingWeight;
    // Render-only inertia, in local body coordinates. Never feed offsets back to the sampled clips.
    public float forward, lateral, drive, bank, rush, gaze, reach, crawl, crawlPhase;
    public float shoulder, sidestepping, catchTime;
    /** Render-only support-hand lift. The server owns the stun deadline. */
    public float flashWeight;
    public float ropeTime, brake, proneKick;
    public boolean onRope, bracing;
    public float[] releasePose, climbBase;
    public SoldierInertialBlend inertia;
    public int rightForearm = -1, leftForearm = -1;
    public int lowerT = SoldierRig.BLEND_MIN, upperT = SoldierRig.BLEND_MIN;
    public float lastUpperTick, lastTwist, lastKick, drawnAge = Float.NaN;
}
