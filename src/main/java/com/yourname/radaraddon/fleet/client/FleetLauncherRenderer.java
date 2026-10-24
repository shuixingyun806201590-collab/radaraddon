package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
public class FleetLauncherRenderer implements BlockEntityRenderer<FleetLauncherBlockEntity> {
 public FleetLauncherRenderer(BlockEntityRendererProvider.Context c){}
 @Override public void render(FleetLauncherBlockEntity be,float pt,PoseStack p,MultiBufferSource b,int light,int overlay){
  if(com.yourname.radaraddon.client.perf.GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_LAUNCHERS))return;
  SamModels.lod(SamModels.far(p,LOD_DIST));
  try{draw(be,pt,p,b,light,overlay);}finally{SamModels.lod(false);}
 }
 /** Beyond this many blocks launchers draw the icon mesh (10-24 hitch: launcher meshes were the main client cost of this mod). */
 static final double LOD_DIST=48;
 private void draw(FleetLauncherBlockEntity be,float pt,PoseStack p,MultiBufferSource b,int light,int overlay){
  float[] a=new float[16];for(int i=0;i<be.kind().cells;i++)a[i]=be.kind().sam()?be.launchAge(i,pt):be.hatch(i,pt);
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180-be.getBlockState().getValue(FleetLauncherBlock.FACING).toYRot()));p.translate(-.5,0,-.5);
  if(be.kind().sam())SamModels.launcher(be.kind(),be.mask(),a,p,b,light,overlay);
  else FleetModels.launcher(be.kind(),be.mask(),a,be.capGone(),p,b,light,overlay);p.popPose();
 }
 @Override public int getViewDistance(){return 256;}
}
