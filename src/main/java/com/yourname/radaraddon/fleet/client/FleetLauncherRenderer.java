package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
public class FleetLauncherRenderer implements BlockEntityRenderer<FleetLauncherBlockEntity> {
 public FleetLauncherRenderer(BlockEntityRendererProvider.Context c){}
 @Override public void render(FleetLauncherBlockEntity be,float pt,PoseStack p,MultiBufferSource b,int light,int overlay){
  float[] a=new float[8];for(int i=0;i<8;i++)a[i]=be.hatch(i,pt);
  p.pushPose();p.translate(.5,0,.5);p.mulPose(Axis.YP.rotationDegrees(180-be.getBlockState().getValue(FleetLauncherBlock.FACING).toYRot()));p.translate(-.5,0,-.5);
  FleetModels.launcher(be.kind(),be.mask(),a,be.capGone(),p,b,light,overlay);p.popPose();
 }
 @Override public int getViewDistance(){return 256;}
}
