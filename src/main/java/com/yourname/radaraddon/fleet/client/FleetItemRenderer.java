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
  p.pushPose();p.translate(.5,.5,.5);p.mulPose(Axis.YP.rotationDegrees(-35));p.mulPose(Axis.ZP.rotationDegrees(55));
  if(s.getItem() instanceof FleetAmmoItem a){float scale=a.round==FleetRound.SPIKE?.5f:a.round==FleetRound.ONIKS?.10f:.16f;p.scale(scale,scale,scale);FleetModels.missile(a.round,20,p,b,light,overlay);}
  else if(s.getItem() instanceof FleetLauncherItem i&&i.getBlock() instanceof FleetLauncherBlock f){float scale=f.kind==FleetLauncherKind.SPIKE_BOX||f.kind==FleetLauncherKind.SPIKE_TWIN?.45f:.09f;p.scale(scale,scale,scale);p.translate(-.5,f.kind==FleetLauncherKind.VLS?4:-4,-.5);FleetModels.launcher(f.kind,0,new float[8],0,p,b,light,overlay);}
  p.popPose();
 }
}
