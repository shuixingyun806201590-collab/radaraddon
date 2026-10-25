package com.verr1.taov.experimental_ai.navigation;

import com.verr1.taov.blocks.cannon_control.big_cannon.AITarget;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirExecutionProfile;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirFinalAvoidanceHint;
import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.base.AbstractDirectionalSafetyIntent;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.service.sampling.AirTerrainSampleResult;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;

public abstract class AbstractFlatTargetIntent extends AbstractDirectionalSafetyIntent {
   protected final String targetKey;

   protected AbstractFlatTargetIntent(String targetKey, @Nullable FlatCommonIntentConfig commonConfig) {
      super(commonConfig);
      this.targetKey = targetKey == null ? "" : targetKey;
   }

   @Nullable
   protected INonNullAITarget resolveTarget(@NotNull AirIntentContext context) {
      AirTargetFrame frame = context.target();
      if (!frame.hasTarget()) {
         return null;
      } else {
         return !this.targetKey.equals(frame.selectedKey()) ? null : frame.selectedTarget();
      }
   }

   @NotNull
   protected Vector3d horizontalToward(@NotNull Vector3dc from, @NotNull Vector3dc to, @NotNull Vector3dc fallback) {
      Vector3d out = new Vector3d(to).sub(from.x(), from.y(), from.z());
      out.y = 0.0;
      return out.lengthSquared() < 1.0E-8 ? VecMath.horizontalizeOrDefault(fallback, fallback) : out.normalize();
   }

   @NotNull
   protected Vector3d horizontalAway(@NotNull Vector3dc from, @NotNull Vector3dc threat, @NotNull Vector3dc fallback) {
      Vector3d out = new Vector3d(from).sub(threat.x(), from.y(), threat.z());
      out.y = 0.0;
      return out.lengthSquared() < 1.0E-8 ? VecMath.horizontalizeOrDefault(fallback, fallback) : out.normalize();
   }

   @NotNull
   protected Vector3d normalizeOrDefault(@NotNull Vector3dc value, @NotNull Vector3dc fallback) {
      return VecMath.normalizeOrDefault(value, fallback);
   }

   protected double desiredAltitudeForTargetOffset(
      @NotNull AirIntentContext context, @NotNull INonNullAITarget target, @NotNull AirTerrainSampleResult terrain, double heightOffset
   ) {
      double terrainBase = terrain.hasPeak() ? terrain.highestTerrainY() : context.sense().surfaceHeight();
      AABBdc aabBdc = target.normalizedAABB();
      double aabbFix = target.position().y() + (aabBdc.maxY() - aabBdc.minY()) * 0.5;
      return Math.max(aabbFix + heightOffset, terrainBase + heightOffset);
   }

   protected double horizontalDot(@NotNull Vector3dc a, @NotNull Vector3dc b) {
      return VecMath.horizontalDot(a, b);
   }

   @NotNull
   protected AirExecutionProfile baselineExecutionProfile() {
      return AirExecutionProfile.baseline();
   }

   @NotNull
   protected AirExecutionProfile lowAltAttackExecutionProfile(@Nullable String reason) {
      return AirExecutionProfile.of(AirFinalAvoidanceHint.lowAltAttack(reason));
   }

   @NotNull
   protected AirExecutionProfile lowAltAttackExecutionProfile(
      @Nullable String reason, @Nullable INonNullAITarget target, double terrainRelaxMultiplier, double targetObstacleScale
   ) {
      AirFinalAvoidanceHint hint = AirFinalAvoidanceHint.lowAltAttack(reason)
         .withTerrainRelaxMultiplier(terrainRelaxMultiplier)
         .withTargetObstacleScale(targetObstacleScale)
         .withTargetShipId(this.resolveTargetShipId(target));
      return AirExecutionProfile.of(hint);
   }

   @NotNull
   protected AirExecutionProfile diveAttackExecutionProfile(@Nullable String reason) {
      return AirExecutionProfile.of(AirFinalAvoidanceHint.diveAttack(reason).withTargetShipId(-1L));
   }

   @NotNull
   protected AirExecutionProfile diveAttackExecutionProfile(@Nullable String reason, long targetShipId) {
      return AirExecutionProfile.of(AirFinalAvoidanceHint.diveAttack(reason).withTargetShipId(targetShipId));
   }

   protected long resolveTargetShipId(@Nullable INonNullAITarget target) {
      return target instanceof AITarget aiTarget ? aiTarget.latestSelectedShip() : -1L;
   }
}
