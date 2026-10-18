package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
public class FleetLauncherRenderer implements BlockEntityRenderer<FleetLauncherBlockEntity> {
 public FleetLauncherRenderer(BlockEntityRendererProvider.Context c){}
 @Override public void render(FleetLauncherBlockEntity be,float pt,PoseStack p,MultiBufferSource b,int light,int overlay){
  float[] a=new float[16];for(int i=0;i<be.kind().cells;i++)a[i]=be.kind().sam()?be.launchAge(i,pt):be.hatch(i,pt);
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180-be.getBlockState().getValue(FleetLauncherBlock.FACING).toYRot()));p.translate(-.5,0,-.5);
  if(be.kind().sam())SamModels.launcher(be.kind(),be.mask(),a,p,b,light,overlay);
  else FleetModels.launcher(be.kind(),be.mask(),a,be.capGone(),p,b,light,overlay);p.popPose();
 }
 @Override public int getViewDistance(){return 256;}
}
