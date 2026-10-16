package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shared geometry origins for Mk 41 cells, physical hinge pivots and loaded rounds. */
public final class NavalLauncherVisual {
 private NavalLauncherVisual(){}
 public static void draw(FleetLauncherKind k,int mask,float[] h,PoseStack p,MultiBufferSource b,int light,int overlay){
  boolean tube=k==FleetLauncherKind.SM6_TUBE,multi=k.cells==8;
  double top=tube?113.6:121.6;
  FleetVisual v=tube?FleetVisual.SM6_TUBE:multi?FleetVisual.MK41_EIGHT:FleetVisual.MK41_SINGLE;
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.XP.rotationDegrees(180));
  FleetModels.draw(v,p,b,light,overlay,root->{
   for(int i=0;i<k.cells;i++){
    float x=multi?(-19.2f+12.8f*(i%4)):0,z=multi?(i<4?-12.48f:12.48f):0;
    int sign=z>=0?1:-1;float halfZ=tube?6.15f:6.9f;
    var pivot=new Vector3f(x,(float)-top-.3f,z+sign*halfZ);
    var pose=FleetHingePose.around(new Quaternionf().rotationX((float)Math.toRadians(-sign*105)*h[i]),pivot);
    var lid=root.getChild("hatch_"+(i+1));lid.x=pose.x();lid.y=pose.y();lid.z=pose.z();lid.xRot=pose.xRot();lid.yRot=pose.yRot();lid.zRot=pose.zRot();
   }
  });
  for(int i=0;i<k.cells;i++)if((mask&(1<<i))!=0&&h[i]>0){
   p.pushPose();p.translate(multi?-1.2+.8*(i%4):0,-(top/16-k.round.halfLength()-.15),multi?(i<4?-.78:.78):0);
   FleetModels.draw(k.round==FleetRound.ESSM?FleetVisual.ESSM:FleetVisual.SM6_STOWED,p,b,light,overlay,null);p.popPose();
  }
  p.popPose();
 }
}
