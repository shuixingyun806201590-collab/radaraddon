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
  SamModels.icon=ctx==ItemDisplayContext.GUI&&!FleetIconCache.baking(); // the cached icon is baked once from the full mesh
  try{draw(s,ctx,p,b,light,overlay);}finally{SamModels.icon=false;}
 }
 private void draw(ItemStack s,ItemDisplayContext ctx,PoseStack p,MultiBufferSource b,int light,int overlay){
  p.pushPose();p.translate(.5,.5,.5);
  float contextScale=ctx==ItemDisplayContext.GUI?1.18f:ctx==ItemDisplayContext.GROUND?.65f:.9f;
  if(s.getItem() instanceof SamComponentItem component){
   var bounds=SamCatalog.get(component.model).bounds;
   double h=bounds[4]-bounds[1],w=bounds[3]-bounds[0],d=bounds[5]-bounds[2];
   float s2=(float)(contextScale/Math.max(.5,Math.max(w*.82+d*.574,h*.94+(d*.82+w*.574)*.342)));
   p.mulPose(Axis.XP.rotationDegrees(20));p.mulPose(Axis.YP.rotationDegrees(-35));p.scale(s2,s2,s2);
   p.translate(-(bounds[0]+bounds[3])/2+.5,-(bounds[1]+bounds[4])/2,-(bounds[2]+bounds[5])/2+.5);
   p.mulPose(Axis.YP.rotationDegrees(180));SamModels.raw(component.model,-1,null,p,b,light,overlay);
  }else if(s.getItem() instanceof MineRailItem rail&&rail.getBlock() instanceof MineRailBlock block){
   p.scale(.85f,.85f,.85f);p.mulPose(Axis.XP.rotationDegrees(25));p.mulPose(Axis.YP.rotationDegrees(-35));p.translate(0,-.25,0);
   MineRailRenderer.draw(block.kind,-1,false,p,b,light,overlay);
  }else if(s.getItem() instanceof NavalMineItem){
   p.scale(.72f,.72f,.72f);p.mulPose(Axis.XP.rotationDegrees(180));FleetModels.draw(FleetVisual.CONTACT_MINE,p,b,light,overlay,null);
  }else if(s.getItem() instanceof FleetAmmoItem a){
   p.mulPose(Axis.YP.rotationDegrees(-25));p.mulPose(Axis.ZP.rotationDegrees(55));
   double length=a.round.halfLength()*2;
   double span=a.round.span();
   float scale=(float)(contextScale/(length*.82+span*.57));p.scale(scale,scale,scale);
   FleetModels.missile(a.round,20,p,b,light,overlay);
  }else if(s.getItem() instanceof FleetLauncherItem i&&i.getBlock() instanceof FleetLauncherBlock f){
   if(f.kind.sam()){
    var bounds=SamCatalog.get(f.kind).bounds;
    double h=bounds[4]-bounds[1],w=bounds[3]-bounds[0],d=bounds[5]-bounds[2];
    float s2=(float)(contextScale/Math.max(w*.82+d*.574,h*.94+(d*.82+w*.574)*.342));
    p.mulPose(Axis.XP.rotationDegrees(20));p.mulPose(Axis.YP.rotationDegrees(-35));p.scale(s2,s2,s2);
    p.translate(-(bounds[0]+bounds[3])/2,-(bounds[1]+bounds[4])/2,-(bounds[2]+bounds[5])/2);
    SamModels.launcher(f.kind,0,null,p,b,light,overlay);p.popPose();return;
   }
   p.mulPose(Axis.XP.rotationDegrees(20));p.mulPose(Axis.YP.rotationDegrees(-35));
   double height=switch(f.kind){case ESSM_VLS,SM6_VLS->8;case ESSM_CELL,SM6_CELL,SM6_TUBE->7.7;case MK62_RACK,KH38MT_RACK,LD10_RACK,KH58_RACK,KH31P_RACK,AIM54_RACK,AIM260_RACK,R37M_RACK,KH35U_RACK,KH32_RACK,AIR_MEDIUM_ANTISHIP_RACK,O25->1;case VIKHR_APU6->1.8;case SEA_SPARROW_QUAD->2;case VLS->10;case ONIKS_TWIN->10;case ONIKS_TUBE->9.6;case SPIKE_BOX->.36;case SPIKE_TWIN->.67;case HARPOON_RACK->1;default->3.5;};
   double width=switch(f.kind){case ESSM_VLS,SM6_VLS->5;case ESSM_CELL,SM6_CELL->1.1;case VLS->4;case ONIKS_TWIN->3;case TERMIT_RACK,TERMIT_BOX->3;case SEA_SPARROW_QUAD->2;default->1;};
   double depth=switch(f.kind){case SPIKE_BOX,SPIKE_TWIN->1.9;case TERMIT_RACK,TERMIT_BOX->8;case ESSM_VLS,SM6_VLS,ONIKS_TWIN->3;case ESSM_CELL,SM6_CELL->1.2;case MK62_RACK->2.75;case KH38MT_RACK->4.2;case LD10_RACK,KH58_RACK,KH31P_RACK,AIM54_RACK,AIM260_RACK,R37M_RACK,KH35U_RACK,KH32_RACK,AIR_MEDIUM_ANTISHIP_RACK,O25->f.kind.round.halfLength()*2;case VIKHR_APU6->3.1;case SEA_SPARROW_QUAD->4;case VLS->2;case HARPOON_RACK->4.75;default->1;};
   float scale=(float)(contextScale/Math.max(width*.82+depth*.574,height*.94+(depth*.82+width*.574)*.342));
   p.scale(scale,scale,scale);
   p.translate(f.kind==FleetLauncherKind.VLS?0:-.5,f.kind==FleetLauncherKind.VLS?4.05:-height/2,f.kind==FleetLauncherKind.VLS?0:-.5);
   if(f.kind==FleetLauncherKind.SEA_SPARROW_QUAD)p.translate(-.5,0,1.5); // box centre sits at (1, -, -1) from the anchor corner
   FleetModels.launcher(f.kind,0,new float[8],0,p,b,light,overlay);
  }
  p.popPose();
 }
}
