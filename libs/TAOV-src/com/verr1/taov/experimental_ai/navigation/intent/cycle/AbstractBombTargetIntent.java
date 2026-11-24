package com.verr1.taov.experimental_ai.navigation.intent.cycle;

import com.verr1.taov.experimental_ai.navigation.AbstractWeaponTargetIntent;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.request.RequestBombRelease;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

public abstract class AbstractBombTargetIntent extends AbstractWeaponTargetIntent {
   protected AbstractBombTargetIntent(String targetKey, @Nullable FlatCommonIntentConfig commonConfig) {
      super(targetKey, commonConfig);
   }

   @Nullable
   protected AirWeaponView resolveBombWeapon(@NotNull AirIntentContext context) {
      return this.resolveWeapon(context, AirWeaponRole.BOMB);
   }

   @NotNull
   @Override
   protected Vector3d leadAimPoint(@NotNull INonNullAITarget target, @NotNull AirWeaponLeadSolution lead) {
      return new Vector3d(lead.leadReferencePoint());
   }

   @NotNull
   @Override
   protected RequestBombRelease buildBombReleaseRequest(@NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return new RequestBombRelease(
         this.intentKey() + ":release:" + context.sense().gameTick(),
         context.sense().gameTick(),
         weapon.id(),
         this.targetKey,
         lead.projectileImpact(),
         lead.timeToReference(),
         lead.axisError(),
         lead.lateralError(),
         this.guidanceDirectionInShip(weapon, lead.selfToLeadDirection()),
         lead.reason()
      );
   }
}
