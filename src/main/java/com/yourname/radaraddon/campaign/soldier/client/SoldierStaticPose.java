package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.SoldierFlourish;
import com.yourname.radaraddon.campaign.soldier.SoldierOutfit;
import com.yourname.radaraddon.campaign.soldier.SoldierPose;
import com.yourname.radaraddon.campaign.soldier.SoldierRig;
import com.yourname.radaraddon.campaign.soldier.SoldierRigPlan;
import com.yourname.radaraddon.campaign.soldier.SoldierRigState;
import com.yourname.radaraddon.fleet.client.SamModels;

/** Bake a settled hold pose once per kind and stance, in the same local space as the live rig. */
final class SoldierStaticPose {
    private static final String[] BONES = {"right_leg", "left_leg", "right_shin", "left_shin",
            "right_arm", "left_arm", "weapon", "head"};

    private SoldierStaticPose() {}

    static boolean sample(String base, int kind, int stance, float[] frame, PoseStack pose) {
        int n = SamModels.soldierNodes(base);
        boolean moving=stance>=SoldierStride.WALK;
        boolean aim=stance==3 || stance>=SoldierStride.READY;
        boolean low=stance==1 || stance>=SoldierStride.LOW && !aim;
        int lower=moving ? (low || aim?SoldierRigPlan.WALK_LOW:SoldierRigPlan.RUN)
                : low ? SoldierRigPlan.CROUCH : SoldierRigPlan.STAND;
        float time=moving?(stance-SoldierStride.WALK)%SoldierStride.STEPS*SoldierRigPlan.CYCLE_TICKS/SoldierStride.STEPS:0;
        String arms=aim?SoldierRigPlan.model(kind,SoldierRigPlan.AIM):base;
        String legs = SoldierRigPlan.model(kind, lower);
        if (n <= 0 || frame.length != n * SoldierRig.STRIDE || SamModels.soldierNodes(legs) != n) return false;

        SoldierRigState r = new SoldierRigState();
        r.kind = kind;
        r.frame = frame;
        r.lowerClip = lower;
        r.upperClip = aim?SoldierRigPlan.AIM:SoldierRigPlan.LOW_READY;
        r.isUpper = SamModels.soldierLayer(base, "spine");
        r.rests = SamModels.soldierRests(base);
        if (r.isUpper == null || r.rests == null) return false;
        r.spine = SamModels.soldierNode(base, "spine");
        r.torso = SamModels.soldierNode(base, "torso");
        r.pelvis = SamModels.soldierNode(base, "pelvis");
        r.rightForearm = SamModels.soldierNode(base, "right_forearm");
        r.leftForearm = SamModels.soldierNode(base, "left_forearm");
        for (int i = 0; i < BONES.length; i++) r.proneNodes[i] = SamModels.soldierNode(base, BONES[i]);
        if (r.spine < 0 || r.torso < 0 || r.pelvis < 0 || r.proneNodes[6] < 0) return false;

        float[] upper = new float[frame.length];
        if (SamModels.soldierNodes(arms)!=n || !SamModels.sampleSoldier(legs, time, frame)
                || !SamModels.sampleSoldier(arms, aim?SoldierPose.SHOULDERED:time, upper)) return false;
        SoldierRig.blend(null, upper, 1, r.isUpper, true, frame);
        int action = stance == 2 ? SoldierPose.PRONE : low?SoldierPose.CROUCH:aim?SoldierPose.AIM:moving?SoldierPose.WALK:SoldierPose.HOLD;
        if(moving && !aim){
            float swing=(float)Math.sin(time*2*Math.PI/SoldierRigPlan.CYCLE_TICKS);
            // Keep the hands and firearm together, with the opposite shoulder leading the stride.
            frame[r.spine*9+4]+=swing*7;
            frame[r.spine*9+3]+=Math.abs(swing)*2;
        }
        r.flat = stance == 2 ? 1 : 0;
        // The settled prone layer raises the weapon and squares the shoulders before the hip rotation.
        SoldierFlourish.apply(r, SoldierOutfit.LINE, 0, action, moving, time, -1, -1, -1, 0, 0);
        if (r.flat > 0) {
            pose.translate(0, SoldierFlourish.hipHeight(r.flat), SoldierFlourish.hipTravel(r.flat));
            pose.mulPose(Axis.XP.rotationDegrees(-90f * SoldierFlourish.fall(r.flat)));
            pose.translate(0, -.75f, 0);
        }
        return true;
    }
}
