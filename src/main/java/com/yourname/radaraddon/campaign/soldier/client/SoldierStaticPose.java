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

/** Sample the live rig only when a new pose slice is uploaded. */
final class SoldierStaticPose {
    private static final String[] BONES = {"right_leg", "left_leg", "right_shin", "left_shin",
            "right_arm", "left_arm", "weapon", "head"};

    private SoldierStaticPose() {}

    static boolean sample(String base, int kind, int slice, float[] frame, PoseStack pose) {
        int n = SamModels.soldierNodes(base);
        boolean moving=slice>=SoldierStride.WALK && slice<SoldierStride.KNEEL_AIM;
        boolean aim=slice==3 || slice>=SoldierStride.READY;
        boolean kick=slice>=SoldierStride.KICK;
        boolean low=slice==1 || slice==SoldierStride.KNEEL_AIM || slice==SoldierStride.KICK+1
                || slice>=SoldierStride.LOW && slice<SoldierStride.CRAWL;
        boolean flat=slice==2 || slice==SoldierStride.PRONE_AIM || slice==SoldierStride.KICK+2
                || slice>=SoldierStride.CRAWL && slice<SoldierStride.READY;
        int lower=moving && !flat ? (low || aim?SoldierRigPlan.WALK_LOW:SoldierRigPlan.RUN)
                : low ? SoldierRigPlan.CROUCH : SoldierRigPlan.STAND;
        // Contact poses for the two low steps, contact and passing poses for a full stride.
        float phase=!moving?0:slice<SoldierStride.LOW?(slice-SoldierStride.WALK)*.25f:(slice&1)*.5f;
        float time=phase*SoldierRigPlan.CYCLE_TICKS;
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
        int action=flat?SoldierPose.PRONE:low?SoldierPose.CROUCH:aim?SoldierPose.AIM:moving?SoldierPose.WALK:SoldierPose.HOLD;
        // The near rig overrides sampled hip/knee angles from its phase. It must match the sampled legs.
        r.phase=phase;
        r.flat=flat?1:0;
        if(flat){
            r.crawl=moving?1:0;
            r.crawlPhase=phase+.25f; // opposite elbow and knee at the two stroke extremes
            r.proneKick=kick?1:0;
        }else if(kick){
            SoldierRig.apply(frame,r.spine,r.torso,0,1);
        }else if(moving && !aim){
            // Swing the supporting shoulder opposite the leading foot, with both hands on the weapon.
            float swing=(float)Math.cos(phase*2*Math.PI);
            frame[r.spine*9+4]+=swing*9;
            frame[r.spine*9+3]-=low?9:2;
        }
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
