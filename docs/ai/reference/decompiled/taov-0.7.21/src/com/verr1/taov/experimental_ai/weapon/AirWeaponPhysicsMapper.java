package com.verr1.taov.experimental_ai.weapon;

import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedProjectileProperties;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedRocketProjectileProperties;
import com.cainiao1053.cbcmoreshells.munitions.racked_projectile.config.RackedTorpedoProjectileProperties;
import com.verr1.taov.experimental_ai.weapon.mount.AirWeaponMountConfig;
import com.verr1.taov.util.RecordReflectionUtils;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;

public final class AirWeaponPhysicsMapper {
   @NotNull
   public AirWeaponPhysics resolve(@NotNull AirWeaponMountConfig config, @Nullable Object property) {
      AirLaunchEnvelope launch = new AirLaunchEnvelope(config.muzzleVelocity(), config.spread(), config.addShipVelocity(), config.addShipAngularVelocity());
      String sourceType = property == null ? "null" : property.getClass().getSimpleName();
      if (property instanceof RackedRocketProjectileProperties rocket) {
         return new AirRocketPhysics(
            launch,
            rocket.ballistics().drag(),
            effectiveGravity(config, rocket.ballistics().gravity()),
            (double)rocket.thrustTime(),
            (double)rocket.steadyStateVel(),
            sourceType
         );
      } else if (property instanceof RackedTorpedoProjectileProperties torpedo) {
         return new AirTorpedoPhysics(
            launch, torpedo.ballistics().drag(), effectiveGravity(config, torpedo.ballistics().gravity()), (double)torpedo.steadyStateVel(), sourceType
         );
      } else if (property instanceof RackedProjectileProperties ballistic) {
         return new AirBallisticPhysics(launch, ballistic.ballistics().drag(), effectiveGravity(config, ballistic.ballistics().gravity()), sourceType);
      } else {
         Optional<BallisticPropertiesComponent> reflected = RecordReflectionUtils.findBallistics(property);
         if (reflected.isPresent()) {
            BallisticPropertiesComponent ballistic = reflected.get();
            return new AirBallisticPhysics(launch, ballistic.drag(), effectiveGravity(config, ballistic.gravity()), sourceType);
         } else {
            return new AirUnknownWeaponPhysics(launch, sourceType, "unsupported_property");
         }
      }
   }

   private static double effectiveGravity(@NotNull AirWeaponMountConfig config, double gravity) {
      return config.noGravity() ? 0.0 : gravity;
   }
}
