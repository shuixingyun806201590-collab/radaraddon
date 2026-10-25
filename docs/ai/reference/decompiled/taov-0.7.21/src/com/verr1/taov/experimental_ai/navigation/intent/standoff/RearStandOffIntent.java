package com.verr1.taov.experimental_ai.navigation.intent.standoff;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.joml.Vector3d;

public final class RearStandOffIntent extends FlatStandOffIntent {
   private final RearStandOffIntentConfig biasedConfig;

   public RearStandOffIntent(String targetKey, RearStandOffIntentConfig config) {
      super(targetKey, config == null ? new RearStandOffIntentConfig() : config);
      this.biasedConfig = config == null ? new RearStandOffIntentConfig() : config;
   }

   @Override
   protected FlatStandOffIntent.EgressPatternSelection selectEgressPattern(AirIntentContext context) {
      INonNullAITarget target = this.resolveTarget(context);
      if (target == null) {
         return super.selectEgressPattern(context);
      } else {
         Vector3d targetVelocityXz = new Vector3d(target.velocity()).setComponent(1, 0.0);
         if (!(targetVelocityXz.lengthSquared() < 1.0E-6) && !(targetVelocityXz.length() < this.biasedConfig.trackRearMinTargetSpeed())) {
            Vector3d trackRear = targetVelocityXz.normalize(new Vector3d()).negate();
            return new FlatStandOffIntent.EgressPatternSelection(trackRear, "track_rear");
         } else {
            return super.selectEgressPattern(context);
         }
      }
   }
}
