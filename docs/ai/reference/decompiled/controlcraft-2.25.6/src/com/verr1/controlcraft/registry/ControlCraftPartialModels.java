package com.verr1.controlcraft.registry;

import com.jozufozu.flywheel.core.PartialModel;
import com.verr1.controlcraft.ControlCraft;

public class ControlCraftPartialModels {
   public static final PartialModel NORMAL_PROPELLER = block("simple_propeller");
   public static final PartialModel NORMAL_PROPELLER_CENTER = block("simple_propeller_center");
   public static final PartialModel SPINALYZR_AXES = block("spinalyzer_axes");
   public static final PartialModel SERVO_TOP = block("servo_top");
   public static final PartialModel CONSTRAINT_SERVO_TOP = block("constraint_revolute_top");
   public static final PartialModel WING_CONTROLLER_TOP = block("wing_controller_top");
   public static final PartialModel WING_CONTROLLER_TOP_WIDER = block("wing_controller_top_wider");
   public static final PartialModel WING_CONTROLLER_TOP_O = block("wing_controller_top_o");
   public static final PartialModel CAMERA_LENS = block("camera_lens");
   public static final PartialModel CAMERA_YAW = block("camera_yaw");
   public static final PartialModel RUDDER_PART = block("rudder");
   public static final PartialModel JET_RUDDER_FLAME = block("jet_rudder_flame");
   public static final PartialModel SOCKET = block("socket");
   public static final PartialModel SPATIAL_CORE = block("spatial_core");
   public static final PartialModel SLIDER_TOP = block("slider_top");
   public static final PartialModel CONSTRAINT_SLIDER_TOP = block("constraint_slider_top");
   public static final PartialModel SLIDER_PILLAR = block("slider_pillar");
   public static final PartialModel CHAIR_HANDLE = block("chair_handle");
   public static final PartialModel CHAIR_GRIP = CHAIR_HANDLE;

   private static PartialModel block(String path) {
      return new PartialModel(ControlCraft.asResource("block/" + path));
   }

   public static void init() {
   }
}
