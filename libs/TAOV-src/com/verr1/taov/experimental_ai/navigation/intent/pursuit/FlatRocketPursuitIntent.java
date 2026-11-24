package com.verr1.taov.experimental_ai.navigation.intent.pursuit;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.weapon.AirPursuitWeaponSolution;
import com.verr1.taov.experimental_ai.navigation.weapon.AirPursuitWeaponSolver;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.List;
import org.jetbrains.annotations.NotNull;

public final class FlatRocketPursuitIntent extends FlatPursuitIntent<FlatRocketPursuitIntentConfig> {
   private static final List<AirWeaponRole> SUPPORTED_ROLES = List.of(AirWeaponRole.ROCKET);

   public FlatRocketPursuitIntent(String targetKey, FlatRocketPursuitIntentConfig config) {
      super(targetKey, config == null ? new FlatRocketPursuitIntentConfig() : config);
   }

   @Override
   protected FlatPursuitIntent.ResolvedWeapon resolvePursuitWeapon(@NotNull AirIntentContext context) {
      return this.resolvePursuitWeapon(context, SUPPORTED_ROLES);
   }

   @Override
   protected AirPursuitWeaponSolution solveWeaponLead(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon) {
      return AirPursuitWeaponSolver.solveRocket(context, target, weapon, this.config.rocketLeadProfile());
   }
}
