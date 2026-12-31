package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierOutfit;
import com.yourname.radaraddon.campaign.soldier.SoldierRigState;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.client.NukeFalloutClient;
import com.yourname.radaraddon.fleet.client.SamModels;
import com.yourname.radaraddon.fleet.client.SamSoldierSuit;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

final class SoldierWardrobe {
    private static final int MARK = SoldierOutfit.COUNT;
    private static final ResourceLocation[][] SKINS = new ResourceLocation[MARK+1][2];
    private static final String[][] MESH = new String[MARK][3];
    private static SamSoldierSuit herder,walker;
    private SoldierWardrobe() {}

    static void reload(ResourceManager resources) {
        SoldierProxyMesh.reset();
        GasMaskModel.reload(resources);
        herder=SamSoldierSuit.load(resources,"bionic_herder");
        walker=SamSoldierSuit.load(resources,"bionic_walker");
        for(int i=0;i<=MARK;i++) {
            String name="dress_"+SoldierOutfit.name(i);
            for(int side=0;side<2;side++) {
                var texture=SamModels.texture(name+(side==SoldierSide.FRIENDLY?"_blue":"_red")+(i==MARK?"_mark":""));
                SKINS[i][side]=resources.getResource(texture).isPresent()?texture:null;
            }
            if(i==MARK) break;
            for(int lod=0;lod<3;lod++) {
                String model=lod==0?name:lod==1?name+"_lite":"dress_far";
                var key=new ResourceLocation("radaraddon","sam_models/"+model+".json");
                MESH[i][lod]=resources.getResource(key).isPresent()?model:null;
            }
        }
    }

    static String farMesh() { return MESH[SoldierOutfit.LINE][2]; }

    static ResourceLocation farSkin(int outfit,int side) {
        return SKINS[SoldierOutfit.valid(outfit)][side==SoldierSide.FRIENDLY?1:0];
    }

    /** One decision for the face, uniform and mask. Keep the normal kit on missing resources. */
    static boolean masked(SoldierMob soldier, String base, float[] frame) {
        return frame != null && GasMaskModel.available() && (soldier.ashFogWalker() || NukeFalloutClient.maskAt(soldier.getX(), soldier.getZ()))
                && SamModels.soldierNodes(base) * 9 == frame.length && SamModels.soldierNode(base, "head") >= 0;
    }

    static SamSoldierSuit suit(SoldierMob s) {
        return s.spiderHerder()?herder:s.ashFogWalker()?walker:null;
    }

    static boolean drawSuit(SoldierMob s,String base,int weapon,float[] frame,int lod,PoseStack pose,
                            MultiBufferSource buffers,int light,int overlay,boolean masked) {
        var suit=suit(s);
        return suit!=null && SamModels.drawSuit(base,suit,s.beaconOperator()||s.smokeOperator(),weapon,
                frame,lod,SoldierLod.EDGE,pose,buffers,light,overlay,masked);
    }

    /** Use the final head transform even while clothing is loading or the legacy rig is selected. */
    static void mask(String base, float[] frame, int lod, PoseStack pose,
                     MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        try {
            if (!SamModels.attachSoldier(base, "head", frame, pose)) return;
            pose.translate(0, 1.5, 0); // All infantry rigs place the head joint 24 model units above the feet.
            GasMaskModel.draw(lod, pose, buffers.getBuffer(RenderType.entityCutoutNoCull(GasMaskModel.SKIN)), light, overlay);
        } finally {
            pose.popPose();
        }
    }

    static boolean draw(SoldierMob soldier, String base, SoldierRigState rig, int lod, PoseStack pose,
                        MultiBufferSource buffers, int light, int overlay, boolean masked) {
        if (drawSuit(soldier,base,rig.proneNodes[6],rig.frame,lod,pose,buffers,light,overlay,masked)) return true;
        int variant=soldier.grenadier()?0:soldier.outfit();
        String mesh=MESH[variant][lod];
        var texture=SKINS[soldier.grenadier()?MARK:variant][soldier.side()==SoldierSide.FRIENDLY?1:0];
        return mesh!=null && texture!=null && SamModels.drawDressed(base,mesh,texture,rig.proneNodes[6],
                rig.frame,lod,SoldierLod.EDGE,pose,buffers,light,overlay,masked);
    }
}
