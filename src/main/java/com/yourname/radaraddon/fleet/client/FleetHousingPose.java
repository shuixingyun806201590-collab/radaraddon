package com.yourname.radaraddon.fleet.client;

import com.yourname.radaraddon.fleet.*;
import net.minecraft.client.model.geom.ModelPart;

/** Broaden the mounting footprint without stretching the twin launch tubes into ovals. */
public final class FleetHousingPose {
 private static final String[] ROUND_PARTS={"left_tube_shell","left_tube_seams","left_bottom_ring","left_top_ring","left_tube_details","left_back_cap","left_front_cap","left_tube_labels",
  "right_tube_shell","right_tube_seams","right_bottom_ring","right_top_ring","right_tube_details","right_back_cap","right_front_cap","right_tube_labels",
  "cradle_rails","cradle_crossbars","cradle_spine","cradle_0_clamps","cradle_pads","cradle_feet","cradle_1_clamps","cradle_pivot"};
 private FleetHousingPose(){}
 public static void apply(FleetVisual visual,ModelPart root){
  if(visual!=FleetVisual.ONIKS_TWIN)return;
  FleetVisualFit fit=FleetVisualFit.of(FleetLauncherKind.ONIKS_TWIN);
  for(String name:ROUND_PARTS)if(root.hasChild(name))root.getChild(name).zScale=fit.x()/fit.z();
 }
}
