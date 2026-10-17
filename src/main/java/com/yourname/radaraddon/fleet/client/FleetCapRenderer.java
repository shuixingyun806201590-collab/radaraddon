package com.yourname.radaraddon.fleet.client;
import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;

public class FleetCapRenderer extends EntityRenderer<FleetCapEntity> {
 public FleetCapRenderer(EntityRendererProvider.Context c){super(c);}
 @Override public ResourceLocation getTextureLocation(FleetCapEntity e){return visual(e.style()).texture;}
 private static FleetVisual visual(int style){return style==5?FleetVisual.SM6_BOOSTER:style==3?FleetVisual.TERMIT:style==4?FleetVisual.ONIKS:style==0?FleetVisual.ONIKS_TUBE:FleetVisual.ONIKS_TWIN;}
 @Override public void render(FleetCapEntity e,float yaw,float pt,PoseStack p,MultiBufferSource b,int light){
  p.pushPose();p.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(pt,e.yRotO,e.getYRot())));p.mulPose(Axis.XP.rotationDegrees(-90-Mth.rotLerp(pt,e.xRotO,e.getXRot())));
  if(e.style()==5){FleetModels.draw(FleetVisual.SM6_BOOSTER,p,b,light,OverlayTexture.NO_OVERLAY,null);p.popPose();return;}
  if(e.style()>=3){
   if(e.style()==3)p.translate(0,-.8,.6);else p.translate(0,FleetOniksGeometry.HEAD_CENTER,0);
   FleetModels.draw(visual(e.style()),p,b,light,OverlayTexture.NO_OVERLAY,root->{
    root.getAllParts().forEach(part->part.visible=false);root.visible=true;
    for(String name:e.style()==3?new String[]{"booster","booster_outlet","booster_mounts"}:new String[]{"launch_head"})
     root.getChild(name).getAllParts().forEach(part->part.visible=true);
   });p.popPose();return;
  }
  if(e.style()!=0){var fit=FleetVisualFit.of(FleetLauncherKind.ONIKS_TWIN);p.scale(fit.x(),fit.y(),fit.z());}
  p.translate(e.style()==0?0:e.style()==1?.65:-.65,4.61,0);
  FleetModels.draw(e.style()==0?FleetVisual.ONIKS_TUBE:FleetVisual.ONIKS_TWIN,p,b,light,OverlayTexture.NO_OVERLAY,root->{
   root.getAllParts().forEach(part->part.visible=false);root.visible=true;
   root.getChild(e.style()==0?"front_cap":e.style()==1?"left_front_cap":"right_front_cap").getAllParts().forEach(part->part.visible=true);
  });p.popPose();
 }
}
