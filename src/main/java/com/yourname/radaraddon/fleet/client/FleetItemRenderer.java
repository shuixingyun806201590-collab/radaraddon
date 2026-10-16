package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.item.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
public class FleetItemRenderer extends BlockEntityWithoutLevelRenderer {
 private static FleetItemRenderer instance;
 public static FleetItemRenderer instance(){if(instance==null)instance=new FleetItemRenderer();return instance;}
 private FleetItemRenderer(){super(Minecraft.getInstance().getBlockEntityRenderDispatcher(),Minecraft.getInstance().getEntityModels());}
 @Override public void renderByItem(ItemStack s,ItemDisplayContext ctx,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.translate(.5,.5,.5);
  float contextScale=ctx==ItemDisplayContext.GUI?1.18f:ctx==ItemDisplayContext.GROUND?.65f:.9f;
  if(s.getItem() instanceof NavalMineItem){
   p.scale(.72f,.72f,.72f);p.mulPose(Axis.XP.rotationDegrees(180));FleetModels.draw(FleetVisual.CONTACT_MINE,p,b,light,overlay,null);
  }else if(s.getItem() instanceof FleetAmmoItem a){
   p.mulPose(Axis.YP.rotationDegrees(-25));p.mulPose(Axis.ZP.rotationDegrees(55));
   double length=switch(a.round){case HARPOON->4.75;case SPIKE->1.8;case ONIKS->8.6;case TERMIT,SM6->6.55;case ESSM->3.66;case MK62->2.2;case KH38MT->4.2;};
   double span=switch(a.round){case HARPOON->.92;case SPIKE->.65;case ONIKS->1.7;case TERMIT->2.4;case SM6->1.08;case ESSM->.61;case MK62->.35;case KH38MT->1.14;};
   float scale=(float)(contextScale/(length*.82+span*.57));p.scale(scale,scale,scale);
   FleetModels.missile(a.round,20,p,b,light,overlay);
  }else if(s.getItem() instanceof FleetLauncherItem i&&i.getBlock() instanceof FleetLauncherBlock f){
   p.mulPose(Axis.XP.rotationDegrees(20));p.mulPose(Axis.YP.rotationDegrees(-35));
   double height=switch(f.kind){case ESSM_CELL,SM6_CELL,ESSM_VLS,SM6_VLS,SM6_TUBE->7.7;case MK62_RACK,KH38MT_RACK->1;case VLS->10;case ONIKS_TUBE,ONIKS_TWIN->9.6;case SPIKE_BOX->.36;case SPIKE_TWIN->.67;case HARPOON_RACK->1;default->3.5;};
   double width=switch(f.kind){case ESSM_VLS,SM6_VLS->3.46;case ESSM_CELL,SM6_CELL->1.1;case VLS->4;case ONIKS_TWIN->2.6;case TERMIT_RACK,TERMIT_BOX->3;default->1;};
   double depth=switch(f.kind){case SPIKE_BOX,SPIKE_TWIN->1.9;case TERMIT_RACK,TERMIT_BOX->8;case ESSM_VLS,SM6_VLS->2.6;case ESSM_CELL,SM6_CELL->1.2;case MK62_RACK->2.2;case KH38MT_RACK->4.2;case VLS->2;case HARPOON_RACK->4.75;default->1;};
   float scale=(float)(contextScale/Math.max(width*.82+depth*.574,height*.94+(depth*.82+width*.574)*.342));
   p.scale(scale,scale,scale);
   p.translate(f.kind==FleetLauncherKind.VLS?0:-.5,f.kind==FleetLauncherKind.VLS?4.05:-height/2,f.kind==FleetLauncherKind.VLS?0:-.5);
   FleetModels.launcher(f.kind,0,new float[8],0,p,b,light,overlay);
  }
  p.popPose();
 }
}
