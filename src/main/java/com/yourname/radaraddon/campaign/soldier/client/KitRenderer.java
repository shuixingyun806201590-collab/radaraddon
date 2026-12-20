package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraft.resources.ResourceLocation;

final class KitRenderer {
    private static final ResourceLocation[] BREAD={
        bread("gun"),bread("box"),bread("stand")
    };
    private static ResourceLocation bread(String part){
        return new ResourceLocation("radaraddon","block/"+KitShape.BREAD_MODEL+"_"+part);
    }
    static boolean available(){
        var manager=Minecraft.getInstance().getModelManager();
        for(var id:BREAD)if(manager.getModel(id)==manager.getMissingModel())return false;
        return true;
    }
    // Reuse the registered block models and atlas, including resource pack overrides.
    private static void bread(PoseStack pose,MultiBufferSource out,int light,int overlay,double open,double reload){
        var mc=Minecraft.getInstance();
        var models=mc.getModelManager();
        var renderer=mc.getBlockRenderer().getModelRenderer();
        var vertices=out.getBuffer(Sheets.cutoutBlockSheet());
        KitShape.bread((part,x,y,z,angle)->{
            pose.pushPose();
            pose.translate(x/32,y/32,z/32);
            if(angle!=0)pose.mulPose(Axis.XP.rotationDegrees((float)angle));
            pose.translate(-KitShape.PX/16.0,-KitShape.PY/16.0,-KitShape.PZ/16.0);
            renderer.renderModel(pose.last(),vertices,null,models.getModel(BREAD[part]),1,1,1,light,overlay,ModelData.EMPTY,null);
            pose.popPose();
        },open,reload);
    }
    private static double reload(SoldierMob s,double now){
        return s.swapTime()==0 ? 0 : (now-s.swapTime())/80;
    }
    static void pose(SoldierMob s,float partial,SoldierRigState rig){
        double now=s.level().getGameTime()+partial;
        KitShape.pose((joint,x,y,z)->{
            int node=switch(joint){
                case 0 -> rig.proneNodes[4];
                case 1 -> rig.rightForearm;
                case 2 -> rig.proneNodes[5];
                case 3 -> rig.leftForearm;
                default -> rig.torso;
            };
            if(node<0)return;
            int i=node*9;
            rig.frame[i+3]=(float)x-rig.rests[node*3];
            rig.frame[i+4]=(float)y-rig.rests[node*3+1];
            rig.frame[i+5]=(float)z-rig.rests[node*3+2];
        },KitShape.open(s.mountTime(),now),reload(s,now));
    }
    static void draw(SoldierMob s,float partial,PoseStack p,MultiBufferSource out,int light,int overlay){
        double now=s.level().getGameTime()+partial;
        bread(p,out,light,overlay,KitShape.open(s.mountTime(),now),reload(s,now));
    }
}
