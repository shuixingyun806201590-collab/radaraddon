package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.AbstractFlatWeaponRunIntent;
import com.verr1.taov.experimental_ai.navigation.weapon.AirLinearWeaponSolver;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;

public abstract class AbstractFlatLinearWeaponIntent<C extends FlatLinearWeaponRunProfile> extends AbstractFlatWeaponRunIntent<C> {
   protected AbstractFlatLinearWeaponIntent(String targetKey, @NotNull C config) {
      super(targetKey, config);
   }

   @NotNull
   @Override
   protected AirWeaponLeadSolution solveWeaponLead(@NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirWeaponView weapon) {
      return this.weaponRole() == AirWeaponRole.TORPEDO
         ? AirLinearWeaponSolver.solveTorpedo(context, target, weapon, this.config.weaponLeadProfile())
         : AirLinearWeaponSolver.solveBouncer(context, target, weapon, this.config.weaponLeadProfile());
   }
}
