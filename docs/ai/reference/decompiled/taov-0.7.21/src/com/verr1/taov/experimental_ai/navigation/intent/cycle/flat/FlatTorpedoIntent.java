package com.verr1.taov.experimental_ai.navigation.intent.cycle.flat;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentState;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import org.jetbrains.annotations.NotNull;

public final class FlatTorpedoIntent extends AbstractFlatLinearWeaponIntent<FlatTorpedoIntentConfig> {
   public FlatTorpedoIntent(String targetKey, FlatTorpedoIntentConfig config) {
      super(targetKey, config == null ? new FlatTorpedoIntentConfig() : config);
   }

   @NotNull
   @Override
   public String intentKey() {
      return this.typeId() + ":" + this.targetKey;
   }

   @NotNull
   @Override
   public String debugSummary(AirIntentState currentState) {
      return "target=" + this.targetKey + ", state=" + currentState.debugSummary();
   }

   @NotNull
   @Override
   protected AirWeaponRole weaponRole() {
      return AirWeaponRole.TORPEDO;
   }

   @NotNull
   @Override
   protected String debugScope() {
      return "torpedo";
   }
}
