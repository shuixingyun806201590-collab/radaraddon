package com.verr1.taov.index;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointType;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.forbes_aa.ForbesAAGunArmInteractionType;
import com.verr1.taov.blocks.gun.ammo.GunAmmoInteractionType;
import com.verr1.taov.blocks.rocket_rack.hellfire.HellFireInteractionType;
import com.verr1.taov.blocks.rocket_rack.multiple.RocketPodInteractionType;
import com.verr1.taov.blocks.rocket_rack.single.RocketRackInteractionType;
import com.verr1.taov.blocks.rocket_rack.tau.TauInteractionType;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;

public class TaovArmInteractionPoints {
   public static final RocketRackInteractionType ROCKET_RACK = register("rocket_rack", RocketRackInteractionType::new);
   public static final RocketPodInteractionType ROCKET_POD = register("rocket_pod", RocketPodInteractionType::new);
   public static final GunAmmoInteractionType GUN_AMMO = register("gun_ammo", GunAmmoInteractionType::new);
   public static final TauInteractionType TAU_RACK = register("tau_rack", TauInteractionType::new);
   public static final HellFireInteractionType HELL_FIRE = register("hell_fire", HellFireInteractionType::new);
   public static final ForbesAAGunArmInteractionType FORBES_AA_GUN = register("forbes_aa_gun", ForbesAAGunArmInteractionType::new);

   private static <T extends ArmInteractionPointType> T register(String id, Function<ResourceLocation, T> factory) {
      T type = (T)factory.apply(TaovMod.asResource(id));
      ArmInteractionPointType.register(type);
      return type;
   }

   public static void register() {
   }
}
