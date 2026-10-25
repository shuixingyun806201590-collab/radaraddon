package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetMotionSample;
import com.verr1.taov.experimental_ai.navigation.service.tracking.AirTargetTrackHistorySnapshot;
import com.verr1.taov.experimental_ai.util.VecMath;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public final class AirTargetTrackPredictor {
   private AirTargetTrackPredictor() {
   }

   @NotNull
   public static AirPredictedTrack predict(@NotNull AirTargetTrackHistorySnapshot history) {
      return predict(history, AirTrackPredictConfig.defaults());
   }

   @NotNull
   public static AirPredictedTrack predict(@NotNull AirTargetTrackHistorySnapshot history, @NotNull AirTrackPredictConfig config) {
      AirTargetMotionSample latest = history.latest();
      if (latest == null) {
         return AirPredictedTrack.linear(new Vector3d(), new Vector3d(), 0.0, config.horizonSeconds(), "no_history");
      } else {
         List<AirTargetMotionSample> samples = tail(history.samples(), config.maximumSamples());
         if (samples.size() < config.minimumSamples()) {
            return AirPredictedTrack.linear(
               latest.position(), latest.velocity(), history.sampleCount() >= 2 ? 0.2 : 0.0, config.horizonSeconds(), "insufficient_history"
            );
         } else {
            double[][] normal = new double[3][3];
            double[] rhs = new double[3];
            int usableIntervals = 0;
            double totalTurn = 0.0;
            double meanSpeed = 0.0;

            for (int i = 1; i < samples.size(); i++) {
               AirTargetMotionSample previous = samples.get(i - 1);
               AirTargetMotionSample current = samples.get(i);
               double dt = current.timeSecondsSince(previous);
               if (!(dt <= 1.0E-6)) {
                  Vector3d v0 = new Vector3d(previous.velocity());
                  Vector3d v1 = new Vector3d(current.velocity());
                  Vector3d midVelocity = midpointVelocity(v0, v1);
                  Vector3d acceleration = v1.sub(v0, new Vector3d()).mul(1.0 / dt);
                  double weight = 0.65 + 0.35 * ((double)i / (double)Math.max(1, samples.size() - 1));
                  accumulateNormalEquation(normal, rhs, midVelocity, acceleration, weight);
                  usableIntervals++;
                  meanSpeed += midVelocity.length();
                  double speed0 = previous.velocity().lengthSquared();
                  double speed1 = current.velocity().lengthSquared();
                  if (speed0 >= 1.0E-6 && speed1 >= 1.0E-6) {
                     Vector3d dir0 = new Vector3d(previous.velocity()).normalize();
                     Vector3d dir1 = new Vector3d(current.velocity()).normalize();
                     totalTurn += dir0.angle(dir1);
                  }
               }
            }

            if (usableIntervals <= 0) {
               return AirPredictedTrack.linear(latest.position(), latest.velocity(), 0.1, config.horizonSeconds(), "degenerate_history");
            } else {
               meanSpeed /= (double)usableIntervals;
               Vector3d angularVelocity = solveLinear3(normal, rhs);
               if (angularVelocity == null) {
                  return AirPredictedTrack.linear(latest.position(), latest.velocity(), 0.1, config.horizonSeconds(), "angular_fit_singular");
               } else {
                  double omega = angularVelocity.length();
                  if (!(totalTurn < config.minimumTurnAngleRad()) && !(omega < config.minimumAngularSpeedRadPerSecond())) {
                     double residual = 0.0;
                     double referenceAcceleration = 0.0;

                     for (int ix = 1; ix < samples.size(); ix++) {
                        AirTargetMotionSample previous = samples.get(ix - 1);
                        AirTargetMotionSample current = samples.get(ix);
                        double dt = current.timeSecondsSince(previous);
                        if (!(dt <= 1.0E-6)) {
                           Vector3d v0 = new Vector3d(previous.velocity());
                           Vector3d v1 = new Vector3d(current.velocity());
                           Vector3d midVelocity = midpointVelocity(v0, v1);
                           Vector3d acceleration = v1.sub(v0, new Vector3d()).mul(1.0 / dt);
                           Vector3d fittedAcceleration = new Vector3d(angularVelocity).cross(midVelocity, new Vector3d());
                           residual += fittedAcceleration.distance(acceleration);
                           referenceAcceleration += Math.max(acceleration.length(), meanSpeed * omega);
                        }
                     }

                     double meanResidual = residual / (double)usableIntervals;
                     double meanReferenceAcceleration = referenceAcceleration / (double)usableIntervals;
                     double fitRatio = meanResidual / Math.max(meanReferenceAcceleration, 0.001);
                     double confidence = VecMath.clamp01(1.0 - fitRatio / config.residualRatioTolerance());
                     return confidence < config.confidenceThreshold()
                        ? AirPredictedTrack.linear(latest.position(), latest.velocity(), confidence, config.horizonSeconds(), "helix_low_confidence")
                        : new AirPredictedTrack(
                           AirPredictedTrackKind.HELIX,
                           latest.position(),
                           latest.velocity(),
                           angularVelocity,
                           meanResidual,
                           confidence,
                           config.horizonSeconds(),
                           "helix_fit"
                        );
                  } else {
                     return AirPredictedTrack.linear(
                        latest.position(),
                        latest.velocity(),
                        0.35,
                        config.horizonSeconds(),
                        totalTurn < config.minimumTurnAngleRad() ? "turn_span_too_small" : "angular_speed_too_small"
                     );
                  }
               }
            }
         }
      }
   }

   @NotNull
   public static AirTrackProjection projectNearest(@NotNull AirPredictedTrack track, @NotNull Vector3dc point, double hintTimeSeconds) {
      return projectNearest(track, point, hintTimeSeconds, AirTrackProjectionConfig.defaults());
   }

   @NotNull
   public static AirTrackProjection projectNearest(
      @NotNull AirPredictedTrack track, @NotNull Vector3dc point, double hintTimeSeconds, @NotNull AirTrackProjectionConfig config
   ) {
      double start = Math.max(0.0, hintTimeSeconds - config.searchBackSeconds());
      double end = Math.max(start + 0.001, hintTimeSeconds + config.searchAheadSeconds());
      double horizon = Math.max(track.horizonSeconds(), start + 0.001);
      start = Math.min(start, horizon);
      end = Math.min(end, horizon);
      if (end <= start + 1.0E-6) {
         AirTrackPoint pointAtStart = track.sample(start);
         return new AirTrackProjection(pointAtStart, pointAtStart.distanceTo(point), true, "projection_clamped");
      } else {
         int coarseSamples = config.coarseSamples();
         double step = (end - start) / (double)coarseSamples;
         double bestTime = start;
         double bestDistanceSq = Double.POSITIVE_INFINITY;

         for (int i = 0; i <= coarseSamples; i++) {
            double time = start + (double)i * step;
            Vector3d delta = track.positionAt(time).sub(point, new Vector3d());
            double distanceSq = delta.lengthSquared();
            if (distanceSq < bestDistanceSq) {
               bestDistanceSq = distanceSq;
               bestTime = time;
            }
         }

         double refinedTime = refineProjectedTime(track, point, bestTime, start, end, config.newtonIterations());
         AirTrackPoint sampled = track.sample(refinedTime);
         return new AirTrackProjection(sampled, sampled.distanceTo(point), true, "projection_local");
      }
   }

   private static double refineProjectedTime(
      @NotNull AirPredictedTrack track, @NotNull Vector3dc point, double seedTime, double lowerBound, double upperBound, int newtonIterations
   ) {
      double current = seedTime;

      for (int i = 0; i < newtonIterations; i++) {
         AirTrackPoint sample = track.sample(current);
         Vector3d delta = sample.position().sub(point, new Vector3d());
         double first = 2.0 * delta.dot(sample.velocity());
         double second = 2.0 * (sample.velocity().lengthSquared() + delta.dot(sample.acceleration()));
         if (Math.abs(second) < 1.0E-6) {
            break;
         }

         double next = current - first / second;
         next = Math.max(lowerBound, Math.min(upperBound, next));
         if (Math.abs(next - current) < 1.0E-4) {
            current = next;
            break;
         }

         current = next;
      }

      return current;
   }

   @NotNull
   private static List<AirTargetMotionSample> tail(@NotNull List<AirTargetMotionSample> samples, int maxSamples) {
      return samples.size() <= maxSamples ? samples : samples.subList(samples.size() - maxSamples, samples.size());
   }

   @NotNull
   private static Vector3d midpointVelocity(@NotNull Vector3dc a, @NotNull Vector3dc b) {
      return new Vector3d((a.x() + b.x()) * 0.5, (a.y() + b.y()) * 0.5, (a.z() + b.z()) * 0.5);
   }

   private static void accumulateNormalEquation(double[][] normal, double[] rhs, @NotNull Vector3dc velocity, @NotNull Vector3dc acceleration, double weight) {
      double[][] row = new double[][]{{0.0, velocity.z(), -velocity.y()}, {-velocity.z(), 0.0, velocity.x()}, {velocity.y(), -velocity.x(), 0.0}};

      for (int i = 0; i < 3; i++) {
         for (int j = 0; j < 3; j++) {
            double sum = 0.0;

            for (int k = 0; k < 3; k++) {
               sum += row[k][i] * row[k][j];
            }

            normal[i][j] = normal[i][j] + sum * weight;
         }

         double rhsContribution = row[0][i] * acceleration.x() + row[1][i] * acceleration.y() + row[2][i] * acceleration.z();
         rhs[i] += rhsContribution * weight;
      }
   }

   @Nullable
   private static Vector3d solveLinear3(double[][] normal, double[] rhs) {
      double[][] augmented = new double[3][4];

      for (int i = 0; i < 3; i++) {
         System.arraycopy(normal[i], 0, augmented[i], 0, 3);
         augmented[i][3] = rhs[i];
      }

      for (int pivot = 0; pivot < 3; pivot++) {
         int bestRow = pivot;
         double bestAbs = Math.abs(augmented[pivot][pivot]);

         for (int row = pivot + 1; row < 3; row++) {
            double candidate = Math.abs(augmented[row][pivot]);
            if (candidate > bestAbs) {
               bestAbs = candidate;
               bestRow = row;
            }
         }

         if (bestAbs < 1.0E-8) {
            return null;
         }

         if (bestRow != pivot) {
            double[] swap = augmented[pivot];
            augmented[pivot] = augmented[bestRow];
            augmented[bestRow] = swap;
         }

         double divisor = augmented[pivot][pivot];

         for (int column = pivot; column < 4; column++) {
            augmented[pivot][column] = augmented[pivot][column] / divisor;
         }

         for (int rowx = 0; rowx < 3; rowx++) {
            if (rowx != pivot) {
               double factor = augmented[rowx][pivot];

               for (int column = pivot; column < 4; column++) {
                  augmented[rowx][column] = augmented[rowx][column] - factor * augmented[pivot][column];
               }
            }
         }
      }

      return new Vector3d(augmented[0][3], augmented[1][3], augmented[2][3]);
   }
}
