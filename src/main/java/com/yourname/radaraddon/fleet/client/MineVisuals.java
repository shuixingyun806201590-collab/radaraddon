package com.yourname.radaraddon.fleet.client;

import net.minecraft.client.model.geom.ModelPart;

/** Rail pitch stays one block. Only the mine above the carriage is enlarged. */
public final class MineVisuals {
 public static final float BODY_SCALE=1f;
 public static final double CART_CENTER=.8666667;
 private MineVisuals(){}
 public static void loadedCart(ModelPart root){
  for(String name:new String[]{"shell","seam","horn_1","horn_2","horn_3","horn_4","horn_5","horn_6","horn_7","horn_8","lifting_eye","tether_socket"}){
   if(!root.hasChild(name))continue;
   ModelPart part=root.getChild(name);
   part.xScale=part.yScale=part.zScale=BODY_SCALE/MineRailRenderer.SCALE;
   // Source mine centre is y=-16.8. Keep its bottom on the existing carriage saddle.
   part.y=4.4f;
  }
 }
}
