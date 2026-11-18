package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SoldierBlend;
import com.yourname.radaraddon.campaign.soldier.SoldierGait;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierPeekView;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import com.yourname.radaraddon.campaign.soldier.SoldierRig;
import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;
import com.yourname.radaraddon.campaign.soldier.SoldierRigState;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;

/**
 * SOLDIER-ANIM sample (off unless -Dradaraddon.soldier.animSample=true; riflemen only): the layered rig. The legs play the lower
 * clip (stand / run / walk low / strafe / crouch) at the gait's phase from the movement in the pelvis frame (SoldierGait); the
 * body from the spine up plays the upper clip (low ready / aim / reload) on the pose clock; each layer blends 4 ticks when its
 * clip changes; the pelvis turns toward the aim while aiming (SoldierRig.pelvisTarget, 30 degrees a tick), the spine twists the
 * rest (+-60) and takes the recoil. False: not drawn here (another pose, another kind, the models still parsing) - the caller
 * draws the old way. Render thread. Top-level class.
 */
public final class SoldierRigRenderer {
    public static final boolean ON = Boolean.getBoolean("radaraddon.soldier.animSample");

    private SoldierRigRenderer() {}

    static boolean render(SoldierMob s, float partial, float age, float dt, boolean first, float kick, int level, PoseStack pose,
                          MultiBufferSource buffers, int light, int overlay) {
        if (!ON || s.kind() != SoldierKind.RIFLE) return false;
        int want = s.clientPose(), before = s.clientBefore();
        if (!SoldierRigPlan.covers(want)) return false;
        String art = SoldierKind.ART[SoldierKind.RIFLE];
        String base = SoldierRigPlan.model(art, SoldierRigPlan.LOW_READY);
        int n = SamModels.soldierNodes(base);
        if (n <= 0) return false;
        SoldierRigState r = s.rig == null ? (s.rig = new SoldierRigState()) : s.rig;
        if (r.isUpper == null || r.isUpper.length != n) {
            r.isUpper = SamModels.soldierLayer(base, "spine");
            if (r.isUpper == null) return false;
            r.spine = SamModels.soldierNode(base, "spine");
            r.torso = SamModels.soldierNode(base, "torso");
            r.pelvis = SamModels.soldierNode(base, "pelvis");
            r.lower = new float[n * 9];
            r.upper = new float[n * 9];
            r.frame = new float[n * 9];
            r.last = new float[n * 9];
            r.lowerFrom = r.upperFrom = null;
            r.lowerClip = r.upperClip = SoldierRigPlan.NONE;
            first = true;
        }
        // the gait: this frame's movement in the pelvis frame
        double x = Mth.lerp(partial, s.xo, s.getX()), z = Mth.lerp(partial, s.zo, s.getZ());
        boolean fresh = first || Double.isNaN(r.lastX) || Float.isNaN(r.pelvisYaw);
        double dx = fresh ? 0 : x - r.lastX, dz = fresh ? 0 : z - r.lastZ;
        r.lastX = x;
        r.lastZ = z;
        float bodyYaw = Mth.rotLerp(partial, s.yBodyRotO, s.yBodyRot), headYaw = Mth.rotLerp(partial, s.yHeadRotO, s.yHeadRot);
        float since = s.tickCount - s.clientChanged() + partial;
        boolean moving = s.walkAnimation.speed() >= 0.01f;
        float[] f = SoldierPose.frame(want, before, since, age, s.walkAnimation.position(partial), !moving);
        int upperClip = (int) f[0] == SoldierPose.AIM ? SoldierRigPlan.AIM : (int) f[0] == SoldierPose.RELOAD ? SoldierRigPlan.RELOAD : SoldierRigPlan.LOW_READY;
        // SOLDIER-ANIM-P: the aim clip at the shouldered frame - the raise is the blend's curve (MOUNT), not the clip's 24 ticks
        if (upperClip == SoldierRigPlan.AIM) f[1] = SoldierPose.SHOULDERED;
        float target = SoldierRig.pelvisTarget(SoldierRigPlan.aims(upperClip), headYaw, bodyYaw);
        r.pelvisYaw = fresh ? target : SoldierBlend.approachYaw(r.pelvisYaw, target, dt, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        double[] fs = SoldierGait.local(dx, dz, r.pelvisYaw);
        r.gaitKind = SoldierGait.kind(r.gaitKind, fs[0], fs[1]);
        r.gaitClip = SoldierGait.clip(r.gaitKind, fs[1], r.gaitClip);
        // SOLDIER-ANIM-P: the peek from the pose and the sideways motion; on the way back the muzzle up (high ready) until home
        SoldierPeekView pv = r.peek;
        if (dt > 0) pv.frame(want, age, fs[1] / dt);   // review S2: a second pass in the same frame (shadows) does not count as standing still
        float sinceReturn = age - pv.returnAge;
        if (want == SoldierPose.CROUCH && !Float.isNaN(pv.returnAge) && (sinceReturn < SoldierPeekView.LEAN_IN || moving && sinceReturn < 20)) upperClip = SoldierRigPlan.HIGH_READY;   // S3: the way back only
        float upperTick = upperClip == SoldierRigPlan.LOW_READY ? SoldierPose.mod(age, SoldierPose.HOLD_LOOP) : upperClip == SoldierRigPlan.HIGH_READY ? 0 : f[1];
        // in a peek "moving" is this frame's own step (the walk animation decays for ticks after a slide: the strafe clip stayed on
        // at the spot and the stand / kneel turn never showed)
        boolean stepping = dt > 0 ? Math.hypot(fs[0], fs[1]) / dt > SoldierPeekView.SIDE_MOVE : r.stepping;
        r.stepping = stepping;
        int lowerClip = SoldierRigPlan.lowerPeek(want, before, pv.peek ? stepping : moving, r.gaitClip, pv.peek, pv.count);
        // SOLDIER-ANIM-P (review: foot slip): the legs turn toward the movement (within +-55) so that it runs along the clip's
        // axis; held while standing (a planted foot must not pivot); the gait's phase
        // then advances in the legs' own frame
        boolean steps = dt > 0 && Math.hypot(fs[0], fs[1]) / dt > SoldierPeekView.SIDE_MOVE;
        // review r2 S2: kept when stopping (turning the legs back at the spot twisted the planted feet); changed on the next step
        float legTarget = steps && SoldierRigPlan.loops(lowerClip) ? SoldierGait.legOffset(r.gaitKind, fs[0], fs[1]) : r.legOffset;
        r.legOffset = fresh ? legTarget : SoldierBlend.approachYaw(r.legOffset, legTarget, dt, SoldierBlend.YAW_MAX, SoldierBlend.YAW_TAU);
        double[] fl = SoldierGait.local(dx, dz, r.pelvisYaw + r.legOffset);
        if (SoldierRigPlan.loops(lowerClip)) r.phase = SoldierGait.advance(r.phase, r.gaitKind, fl[0], fl[1], SoldierRigPlan.STRIDE[lowerClip]);
        float lowerTick = SoldierRigPlan.loops(lowerClip) ? (float) (r.phase * SoldierRigPlan.CYCLE_TICKS) : 0;
        r.lastLowerTick = lowerTick;
        String lowerId = SoldierRigPlan.model(art, lowerClip), upperId = SoldierRigPlan.model(art, upperClip);
        if (!SamModels.sampleSoldier(lowerId, lowerTick, r.lower) || !SamModels.sampleSoldier(upperId, upperTick, r.upper)) return false;
        // each layer blends from what was last drawn when its clip changes
        if (lowerClip != r.lowerClip) { r.lowerFrom = first ? null : r.last.clone(); r.lowerAt = age; r.lowerClip = lowerClip; }
        if (upperClip != r.upperClip) {
            // SOLDIER-ANIM-P: up into the aim with the overshooting MOUNT curve; into high ready out-quad over 3 ticks; else 4 ticks
            r.upperCurve = upperClip == SoldierRigPlan.AIM && (r.upperClip == SoldierRigPlan.LOW_READY || r.upperClip == SoldierRigPlan.HIGH_READY) ? SoldierRig.MOUNT
                    : upperClip == SoldierRigPlan.HIGH_READY ? SoldierRig.OUT_QUAD : -1;
            r.upperFrom = first ? null : r.last.clone(); r.upperAt = age; r.upperClip = upperClip;
        }
        float wl = r.lowerFrom == null ? 1f : SoldierBlend.weight(age - r.lowerAt);
        float tu = age - r.upperAt;
        float wu = r.upperFrom == null ? 1f : r.upperCurve == SoldierRig.MOUNT ? SoldierRig.ease(SoldierRig.MOUNT, tu)
                : r.upperCurve == SoldierRig.OUT_QUAD ? SoldierRig.ease(SoldierRig.OUT_QUAD, tu / SoldierPeekView.LEAN_IN) : SoldierBlend.weight(tu);
        boolean upperDone = r.upperCurve == SoldierRig.MOUNT ? tu >= SoldierRig.MOUNT_END : wu >= 1f;
        if (wl >= 1f) r.lowerFrom = null;
        if (upperDone) { r.upperFrom = null; wu = 1f; }
        SoldierRig.blend(r.lowerFrom, r.lower, wl, r.isUpper, false, r.frame);
        SoldierRig.blend(r.upperFrom, r.upper, wu, r.isUpper, true, r.frame);
        System.arraycopy(r.frame, 0, r.last, 0, r.frame.length);   // the blend base: before twist, lean and kick
        r.lastUpperW = r.upperFrom == null ? 1f : wu;
        r.lastLean = pv.side * pv.lean(age);
        SoldierRig.lean(r.frame, r.spine, -r.lastLean);   // + side = the soldier's right = model -Rz (model faces -z)
        SoldierRig.apply(r.frame, r.spine, r.torso, SoldierRig.twist(headYaw, r.pelvisYaw), s.deathTime > 0 ? 0f : kick);
        SoldierRig.turnLegs(r.frame, r.pelvis, r.spine, r.legOffset);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180f - r.pelvisYaw));
        if (s.deathTime > 0) {
            float d = Mth.sqrt((s.deathTime + partial - 1f) / 20f * 1.6f);
            pose.mulPose(Axis.ZP.rotationDegrees(Math.min(1f, d) * 90f));
        }
        boolean drawn = SamModels.drawSoldierRig(lowerId, r.frame, level, SoldierLod.EDGE, pose, buffers, light, overlay);
        pose.popPose();
        return drawn;
    }
}
