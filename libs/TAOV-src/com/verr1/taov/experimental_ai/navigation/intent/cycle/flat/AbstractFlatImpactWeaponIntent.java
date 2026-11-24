package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.AbstractFlatWeaponRunIntent;
import com.verr1.taov.experimental_ai.navigation.request.AirIntentRequest;
import com.verr1.taov.experimental_ai.navigation.weapon.AirBallisticWeaponSolver;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;

public abstract class AbstractFlatImpactWeaponIntent<C extends FlatImpactWeaponRunProfile> extends AbstractFlatWeaponRunIntent<C> {
   protected AbstractFlatImpactWeaponIntent(String targetKey, @NotNull C config) {
      super(targetKey, config);
   }

   @NotNull
   @Override
   protected AirWeaponLeadSolution solveWeaponLead(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon) {
      return this.weaponRole() == AirWeaponRole.BOMB
         ? AirBallisticWeaponSolver.solveBomb(context, target, weapon, this.config.weaponLeadProfile())
         : AirBallisticWeaponSolver.solveRocket(context, target, weapon, this.config.weaponLeadProfile());
   }

   @NotNull
   @Override
   protected AirIntentRequest buildReleaseRequest(@NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return (AirIntentRequest)(this.weaponRole() == AirWeaponRole.BOMB
         ? this.buildBombReleaseRequest(context, weapon, lead)
         : this.buildWeaponReleaseRequest(context, weapon, lead));
   }
}
