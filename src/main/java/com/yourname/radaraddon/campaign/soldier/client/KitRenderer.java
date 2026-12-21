package com.yourname.radaraddon.campaign.soldier.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.soldier.*;
import net.minecraft.client.Minecraft;
import com.yourname.radaraddon.fleet.client.SamModels;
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
    private static final String[] HAND={"","field_s12","field_1897","field_fal"};
    private static final String[] MAG={"","field_s12_mag","field_1897_slide","field_fal_mag"};
    static boolean available(int k){
        if(k<1||k>5)return false;
        if(k<=3)return SamModels.soldierNodes(HAND[k])>0 && (MAG[k]==null || SamModels.soldierNodes(MAG[k])>0);
        if(k==4){
            boolean ok=true;
            for(String part:TowPose.MESH)ok&=SamModels.soldierNodes(part)>0;
            return ok;
        }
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
        return s.swapTime()==0 ? 0 : (now-s.swapTime())/(s.kit()==4?160:80);
    }
    static void pose(SoldierMob s,float partial,SoldierRigState rig){
        double now=s.level().getGameTime()+partial;
        KitShape.Joint jointPose=(joint,x,y,z)->{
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
        };
        double open=KitShape.open(s.mountTime(),now);
        if(s.kit()==4)TowPose.pose(jointPose,open,reload(s,now));
        else KitShape.pose(jointPose,open,reload(s,now));
    }
    private static void held(double shift,String base,String node,String name,SoldierRigState rig,int level,
                             PoseStack pose,MultiBufferSource out,int light,int overlay){
        pose.pushPose();
        if(SamModels.attachSoldier(base,node,rig.frame,pose)){
            if(shift!=0)pose.translate(0,0,shift);
            SamModels.rawSoldier(name,0,level,SoldierLod.EDGE,pose,out,light,overlay);
        }
        pose.popPose();
    }
    static void draw(SoldierMob s,float partial,String base,SoldierRigState rig,int level,
                     PoseStack p,MultiBufferSource out,int light,int overlay){
        int kit=s.kit();
        if(kit<=3){
            held(0,base,"weapon",HAND[kit],rig,level,p,out,light,overlay);
            if(kit==2){
                double t=(s.tickCount-s.shotAt()+partial-1.5)/8;
                double stroke=t>0 && t<1 ? (1-Math.cos(t*2*Math.PI))*1.75/32 : 0;
                held(stroke,base,"weapon",MAG[kit],rig,level,p,out,light,overlay);
            }else held(0,base,"magazine",MAG[kit],rig,level,p,out,light,overlay);
            return;
        }
        double now=s.level().getGameTime()+partial;
        if(kit==5){
            bread(p,out,light,overlay,KitShape.open(s.mountTime(),now),reload(s,now));
            return;
        }
        TowPose.draw((id,x,y,z,yaw,pitch)->{
            p.pushPose();p.translate(x/32,y/32,z/32);
            if(yaw!=0)p.mulPose(Axis.YP.rotationDegrees((float)yaw));
            if(pitch!=0)p.mulPose(Axis.XP.rotationDegrees((float)pitch));
            SamModels.rawSoldier(TowPose.MESH[id],0,level,SoldierLod.EDGE,p,out,light,overlay);
            p.popPose();
        },KitShape.open(s.mountTime(),now),reload(s,now));
    }
}
