package com.verr1.taov.index;

import com.simibubi.create.foundation.data.CreateRegistrate;
import com.tterrag.registrate.util.entry.RegistryEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.effects.InFireControlEffect;
import com.verr1.taov.effects.ShipProtectionEffect;
import com.verr1.taov.effects.SurrenderEffect;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

public class TaovEffects {
   public static final CreateRegistrate REGISTRATE = TaovMod.REGISTRATE;
   public static final RegistryEntry<MobEffect> SHIP_PROTECTION_EFFECT = REGISTRATE.simple(
      "ship_protection", Registries.f_256929_, () -> new ShipProtectionEffect(MobEffectCategory.BENEFICIAL, 6750122)
   );
   public static final RegistryEntry<MobEffect> SURRENDER_EFFECT = REGISTRATE.simple(
      "surrender", Registries.f_256929_, () -> new SurrenderEffect(MobEffectCategory.HARMFUL, 6750122)
   );
   public static final RegistryEntry<MobEffect> IN_FIRE_CONTROL_EFFECT = REGISTRATE.simple(
      "in_fire_control", Registries.f_256929_, () -> new InFireControlEffect(MobEffectCategory.NEUTRAL, 6750122)
   );

   public static void register() {
   }
}
