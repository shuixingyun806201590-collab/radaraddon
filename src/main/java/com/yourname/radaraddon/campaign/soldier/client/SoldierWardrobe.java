package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.campaign.soldier.SoldierLod;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierOutfit;
import com.yourname.radaraddon.campaign.soldier.SoldierRigState;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;
import com.yourname.radaraddon.fleet.client.SamModels;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;

final class SoldierWardrobe {
    private static final int MARK = SoldierOutfit.COUNT;
    private static final ResourceLocation[][] SKINS = new ResourceLocation[MARK+1][2];
    private static final String[][] MESH = new String[MARK][3];
    private SoldierWardrobe() {}

    static void reload(ResourceManager resources) {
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

    static boolean draw(SoldierMob soldier, String base, SoldierRigState rig, int lod, PoseStack pose,
                        MultiBufferSource buffers, int light, int overlay) {
        int variant=soldier.grenadier()?0:soldier.outfit();
        String mesh=MESH[variant][lod];
        var texture=SKINS[soldier.grenadier()?MARK:variant][soldier.side()==SoldierSide.FRIENDLY?1:0];
        return mesh!=null && texture!=null && SamModels.drawDressed(base,mesh,texture,rig.proneNodes[6],
                rig.frame,lod,SoldierLod.EDGE,pose,buffers,light,overlay);
    }
}
