package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.WeakHashMap;
public class FleetLauncherRenderer implements BlockEntityRenderer<FleetLauncherBlockEntity> {
 private final WeakHashMap<FleetLauncherBlockEntity,Boolean> farState=new WeakHashMap<>();
 public FleetLauncherRenderer(BlockEntityRendererProvider.Context c){}
 @Override public void render(FleetLauncherBlockEntity be,float pt,PoseStack p,MultiBufferSource b,int light,int overlay){
  if(com.yourname.radaraddon.client.perf.GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_LAUNCHERS))return;
  long start=CombatPerfProbe.start();
  if(start!=0)CombatPerfProbe.count(CombatPerfProbe.MODEL_COUNT);
  boolean far;
  if(be.intact() && be.getLevel()==net.minecraft.client.Minecraft.getInstance().level &&
          (be.kind()==FleetLauncherKind.PATRIOT_PAC2 || be.kind()==FleetLauncherKind.PATRIOT_PAC3_MSE)){
   var pose=p.last().pose();
   double d=Math.sqrt(pose.m30()*pose.m30()+pose.m31()*pose.m31()+pose.m32()*pose.m32());
   int band=com.yourname.radaraddon.campaign.client.GroundScene.nativeLevel(be.getBlockPos(),
           be.kind()==FleetLauncherKind.PATRIOT_PAC2?0:1,d,-1);
   if(band<0){CombatPerfProbe.end(CombatPerfProbe.MODEL_NS,start);return;}
   far=band>0;
  }else{
   boolean wasFar=Boolean.TRUE.equals(farState.get(be));
   far=SamModels.farHysteresis(p,wasFar,LOD_NEAR_DIST,LOD_FAR_DIST);
   if(far!=wasFar)farState.put(be,far);
  }
  SamModels.lod(far);
  try{draw(be,pt,p,b,light,overlay);}finally{SamModels.lod(false);CombatPerfProbe.end(CombatPerfProbe.MODEL_NS,start);}
 }
 static final double LOD_NEAR_DIST=48, LOD_FAR_DIST=64;
 private void draw(FleetLauncherBlockEntity be,float pt,PoseStack p,MultiBufferSource b,int light,int overlay){
  if(!be.intact())return; // a launcher entity left under another block (a contraption swap, KH38 crash 10-25): nothing to draw
  float[] a=new float[16];for(int i=0;i<be.kind().cells;i++)a[i]=be.kind().sam()?be.launchAge(i,pt):be.hatch(i,pt);
  p.pushPose();shift(be,p);p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180-be.getBlockState().getValue(FleetLauncherBlock.FACING).toYRot()));p.translate(-.5,0,-.5);
  if(be.kind().sam())SamModels.launcher(be.kind(),be.mask(),a,p,b,light,overlay);
  else FleetModels.launcher(be.kind(),be.mask(),a,be.capGone(),p,b,light,overlay,be.getLevel()==net.minecraft.client.Minecraft.getInstance().level);p.popPose();
 }
 /** Wrench nudge (RackVisualShift): world-axis pixels before facing rotation, same as the baked-model racks. */
 private static void shift(FleetLauncherBlockEntity be,PoseStack p){
  if(!RackVisualShift.isTunable(be.getBlockState()))return;
  int packed=RackVisualShift.readForge(be);if(packed==0)packed=RackVisualShift.cachedPacked(be.getBlockPos());if(packed==0)return;
  p.translate(RackVisualShift.unpackX(packed)/16.0,RackVisualShift.unpackY(packed)/16.0,RackVisualShift.unpackZ(packed)/16.0);
 }
 @Override public int getViewDistance(){return 512;}
}
