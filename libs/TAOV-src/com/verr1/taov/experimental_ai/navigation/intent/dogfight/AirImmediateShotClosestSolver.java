package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirBallisticPhysics;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirImmediateShotClosestSolver {
   private AirImmediateShotClosestSolver() {
   }

   @NotNull
   public static AirImmediateShotClosestResult solve(
      @NotNull AirSenseFrame sense, @NotNull AirWeaponView weapon, @NotNull Vector3dc shootDirection, @NotNull AirPredictedTrack track
   ) {
      return solve(sense, weapon, shootDirection, track, AirImmediateShotClosestConfig.defaults());
   }

   @NotNull
   public static AirImmediateShotClosestResult solve(
      @NotNull AirSenseFrame sense,
      @NotNull AirWeaponView weapon,
      @NotNull Vector3dc shootDirection,
      @NotNull AirPredictedTrack track,
      @NotNull AirImmediateShotClosestConfig config
   ) {
      AirBallisticPhysics physics = AirDogfightBallistics.ballisticPhysics(weapon);
      if (physics == null) {
         return AirImmediateShotClosestResult.invalid(AirDogfightBallistics.tossPosition(weapon), AirTrackPoint.origin(0.0), "missing_ballistic_physics");
      } else if (physics.launchEnvelope().muzzleVelocity() <= 1.0E-6) {
         return AirImmediateShotClosestResult.invalid(AirDogfightBallistics.tossPosition(weapon), AirTrackPoint.origin(0.0), "zero_muzzle_velocity");
      } else {
         Vector3d normalizedShoot = VecMath.normalizeOrDefault(shootDirection, sense.front());
         double start = config.minimumTimeSeconds();
         double end = Math.min(config.maximumTimeSeconds(), Math.max(track.horizonSeconds(), start));
         if (end <= start + 1.0E-6) {
            end = config.maximumTimeSeconds();
         }

         int sampleCount = config.sampleCount();
         double step = sampleCount <= 1 ? 0.0 : (end - start) / (double)(sampleCount - 1);
         double[] times = new double[sampleCount];
         double[] distanceSquares = new double[sampleCount];
         int bestIndex = 0;

         for (int i = 0; i < sampleCount; i++) {
            double time = start + (double)i * step;
            Vector3d bulletPosition = AirDogfightBallistics.projectilePositionAt(sense, weapon, physics, normalizedShoot, time);
            AirTrackPoint trackPoint = track.sample(time);
            times[i] = time;
            distanceSquares[i] = bulletPosition.distanceSquared(trackPoint.position());
            if (distanceSquares[i] < distanceSquares[bestIndex]) {
               bestIndex = i;
            }
         }

         double refinedTime = times[bestIndex];
         if (bestIndex > 0 && bestIndex < sampleCount - 1 && step > 1.0E-6) {
            double left = distanceSquares[bestIndex - 1];
            double center = distanceSquares[bestIndex];
            double right = distanceSquares[bestIndex + 1];
            double denominator = left - 2.0 * center + right;
            if (Math.abs(denominator) > 1.0E-8) {
               double offset = 0.5 * (left - right) / denominator;
               offset = VecMath.clamp(offset, -1.0, 1.0);
               refinedTime = times[bestIndex] + offset * step;
            }
         }

         Vector3d refinedBulletPosition = AirDogfightBallistics.projectilePositionAt(sense, weapon, physics, normalizedShoot, refinedTime);
         AirTrackPoint refinedTrackPoint = track.sample(refinedTime);
         return new AirImmediateShotClosestResult(
            refinedTime, refinedBulletPosition, refinedTrackPoint, refinedBulletPosition.distance(refinedTrackPoint.position()), true, "closest_sampled"
         );
      }
   }
}
