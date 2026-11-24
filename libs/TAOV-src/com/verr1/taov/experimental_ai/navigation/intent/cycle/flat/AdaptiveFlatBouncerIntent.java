package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.weapon.AirLinearWeaponSolver;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;

public final class AdaptiveFlatBouncerIntent extends AbstractAdaptiveFlatLinearWeaponIntent<AdaptiveFlatBouncerIntentConfig> {
   public AdaptiveFlatBouncerIntent(String targetKey, AdaptiveFlatBouncerIntentConfig config) {
      super(targetKey, Objects.requireNonNullElseGet(config, AdaptiveFlatBouncerIntentConfig::new));
   }

   @NotNull
   @Override
   protected AirWeaponRole weaponRole() {
      return AirWeaponRole.BOUNCER;
   }

   @NotNull
   @Override
   protected AirWeaponLeadSolution solveWeaponLead(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon) {
      return AirLinearWeaponSolver.solveBouncer(context, target, weapon, this.config.weaponLeadProfile());
   }
}
