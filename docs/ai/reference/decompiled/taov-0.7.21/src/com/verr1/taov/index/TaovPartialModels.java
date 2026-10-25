package com.verr1.taov.index;

import com.jozufozu.flywheel.core.PartialModel;
import com.verr1.taov.TaovMod;

public class TaovPartialModels {
   public static final PartialModel RADAR_TOP = block("partials/radar_top");
   public static final PartialModel TAU = block("partials/tau_on_rack");
   public static final PartialModel GUN_BARREL = block("partials/gun_barrel");
   public static final PartialModel MACHINE_GUN_BARREL = block("partials/machine_gun_barrel");
   public static final PartialModel AMMO_RACK = block("partials/ammo_rack");
   public static final PartialModel SMALL_ROCKET = block("partials/small_rocket");

   private static PartialModel block(String path) {
      return new PartialModel(TaovMod.asResource("block/" + path));
   }

   public static void init() {
   }
}
