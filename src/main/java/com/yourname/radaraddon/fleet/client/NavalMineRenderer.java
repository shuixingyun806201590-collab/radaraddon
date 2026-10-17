package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.NavalMineEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

public final class NavalMineRenderer extends EntityRenderer<NavalMineEntity> {
 public NavalMineRenderer(EntityRendererProvider.Context c){super(c);shadowRadius=.2f;}
 @Override public ResourceLocation getTextureLocation(NavalMineEntity e){return (e.contact()?FleetVisual.CONTACT_MINE:FleetVisual.MK62).texture;}
 @Override public void render(NavalMineEntity e,float yaw,float pt,PoseStack p,MultiBufferSource b,int light){
  p.pushPose();
  p.translate(0,e.bodyOffset(),0);
  if(e.contact()){
   if(e.railDrop()&&!e.isInWater()&&e.cableLength()==0){
    p.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(pt,e.yRotO,e.getYRot())));p.mulPose(Axis.XP.rotationDegrees(Mth.rotLerp(pt,e.xRotO,e.getXRot())));
    p.translate(0,-MineVisuals.CART_CENTER,0);p.mulPose(Axis.XP.rotationDegrees(180));p.scale(MineRailRenderer.SCALE,MineRailRenderer.SCALE,MineRailRenderer.SCALE);
    FleetModels.draw(FleetVisual.MINE_CART,p,b,light,OverlayTexture.NO_OVERLAY,MineVisuals::loadedCart);p.popPose();return;
   }
   double length=e.cableLength(pt);
   if(length>0){
    p.pushPose();p.translate(0,-length-.4,0);if(e.railDrop())p.scale(MineRailRenderer.SCALE,MineRailRenderer.SCALE,MineRailRenderer.SCALE);p.mulPose(Axis.XP.rotationDegrees(180));
    FleetModels.draw(FleetVisual.MINE_ANCHOR,p,b,light,OverlayTexture.NO_OVERLAY,null);p.popPose();
    // Thin solid-looking tether with the standard line shader, no second world render pass.
    LevelRenderer.renderLineBox(p,b.getBuffer(RenderType.lines()),new AABB(-.012,-length,-.012,.012,-.45,.012),.2f,.23f,.24f,1);
   }
   p.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(pt,e.yRotO,e.getYRot())));
   p.mulPose(Axis.XP.rotationDegrees(Mth.rotLerp(pt,e.xRotO,e.getXRot())));
   p.scale(MineVisuals.BODY_SCALE,MineVisuals.BODY_SCALE,MineVisuals.BODY_SCALE);
   p.mulPose(Axis.XP.rotationDegrees(180));
  }else{
   float sc=1.25f;
   // #region agent log
   if(e.railDrop()&&e.tickCount%40==0){
    try{
     if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
      "{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"C1\",\"runId\":\"post-fix\",\"location\":\"NavalMineRenderer.render\",\"message\":\"draw\",\"data\":{\"id\":"
       +e.getId()+",\"age\":"+e.tickCount+",\"y\":"+e.getY()+",\"sc\":"+sc
       +"},\"timestamp\":"+System.currentTimeMillis()+"}\n",
      java.nio.charset.StandardCharsets.UTF_8,
      java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
    }catch(Throwable ignoredLog){}
   }
   // #endregion
   p.scale(sc,sc,sc);
   p.mulPose(Axis.YP.rotationDegrees(Mth.rotLerp(pt,e.yRotO,e.getYRot())));
   p.mulPose(Axis.XP.rotationDegrees(-90-Mth.rotLerp(pt,e.xRotO,e.getXRot())));
  }
  FleetModels.draw(e.contact()?FleetVisual.CONTACT_MINE:FleetVisual.MK62,p,b,light,OverlayTexture.NO_OVERLAY,null);
  p.popPose();super.render(e,yaw,pt,p,b,light);
 }
}
