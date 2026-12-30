package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.client.MunitionSmoothing;
public class FleetMissileRenderer<T extends Entity> extends EntityRenderer<T> {
 public FleetMissileRenderer(EntityRendererProvider.Context c){super(c);}
 @Override public ResourceLocation getTextureLocation(T e){var r=FleetRound.of(e);return r.sam()?SamModels.texture(SamCatalog.model(r)):r.meshModel()?SamModels.texture(r.id):FleetModels.missile(r).texture;}
 @Override public void render(T e,float yaw,float pt,PoseStack p,MultiBufferSource b,int light){
  if(com.yourname.radaraddon.client.perf.GpuProbe.off(com.yourname.radaraddon.client.perf.GpuProbe.AB_MISSILES))return;
  float age=e instanceof FleetCruisemissileEntity f?f.flightAge():e instanceof S25RocketEntity s?s.flightAge():((SpikeTvguidedEntity)e).flightAge();
  p.pushPose();
  float drawYaw=MunitionSmoothing.yaw(e,pt),drawPitch=MunitionSmoothing.pitch(e,pt);
  var release=com.yourname.radaraddon.client.RackReleaseVisualClient.apply(p,e,pt,drawYaw,drawPitch);
  if(release!=null){drawYaw=release.yRot();drawPitch=release.xRot();}
  p.mulPose(Axis.YP.rotationDegrees(drawYaw));p.mulPose(Axis.XP.rotationDegrees(-90-drawPitch));
  SamModels.lod(SamModels.far(p,64)); // far missiles: icon mesh
  try{
   var round=FleetRound.of(e);
   if(round.sam())SamModels.missile(round,p,b,light,OverlayTexture.NO_OVERLAY,true);
   else FleetModels.missile(round,age+pt,e instanceof FleetCruisemissileEntity f?f.detached():0,p,b,light,OverlayTexture.NO_OVERLAY);}finally{SamModels.lod(false);}
  p.popPose();super.render(e,yaw,pt,p,b,light);
 }
}
