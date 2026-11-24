package com.verr1.taov.experimental_ai.navigation.intent.dogfight;

import com.verr1.taov.experimental_ai.util.VecMath;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public record AirPredictedTrack(
   AirPredictedTrackKind kind,
   Vector3d originPosition,
   Vector3d originVelocity,
   Vector3d angularVelocity,
   double fitResidual,
   double confidence,
   double horizonSeconds,
   String reason
) {
   public AirPredictedTrack(
      AirPredictedTrackKind kind,
      Vector3d originPosition,
      Vector3d originVelocity,
      Vector3d angularVelocity,
      double fitResidual,
      double confidence,
      double horizonSeconds,
      String reason
   ) {
      kind = kind == null ? AirPredictedTrackKind.LINEAR : kind;
      originPosition = originPosition == null ? new Vector3d() : new Vector3d(originPosition);
      originVelocity = originVelocity == null ? new Vector3d() : new Vector3d(originVelocity);
      angularVelocity = angularVelocity == null ? new Vector3d() : new Vector3d(angularVelocity);
      fitResidual = Math.max(0.0, fitResidual);
      confidence = VecMath.clamp01(confidence);
      horizonSeconds = Math.max(0.1, horizonSeconds);
      reason = reason == null ? "predicted_track" : reason;
      this.kind = kind;
      this.originPosition = originPosition;
      this.originVelocity = originVelocity;
      this.angularVelocity = angularVelocity;
      this.fitResidual = fitResidual;
      this.confidence = confidence;
      this.horizonSeconds = horizonSeconds;
      this.reason = reason;
   }

   @NotNull
   public static AirPredictedTrack linear(
      @NotNull Vector3dc originPosition, @NotNull Vector3dc originVelocity, double confidence, double horizonSeconds, @NotNull String reason
   ) {
      return new AirPredictedTrack(
         AirPredictedTrackKind.LINEAR, new Vector3d(originPosition), new Vector3d(originVelocity), new Vector3d(), 0.0, confidence, horizonSeconds, reason
      );
   }

   public boolean isHelix() {
      return this.kind == AirPredictedTrackKind.HELIX && this.angularVelocity.lengthSquared() >= 1.0E-8;
   }

   @NotNull
   public AirTrackPoint sample(double timeSeconds) {
      double time = Math.max(0.0, timeSeconds);
      return new AirTrackPoint(time, this.positionAt(time), this.velocityAt(time), this.accelerationAt(time));
   }

   @NotNull
   public Vector3d positionAt(double timeSeconds) {
      double time = Math.max(0.0, timeSeconds);
      if (!this.isHelix()) {
         return new Vector3d(this.originPosition).fma(time, this.originVelocity);
      } else {
         AirPredictedTrack.HelixBasis basis = this.helixBasis();
         double omega = basis.omega();
         double phase = omega * time;
         double sin = Math.sin(phase);
         double cos = Math.cos(phase);
         return new Vector3d(this.originPosition)
            .fma(time, basis.parallelVelocity())
            .add(new Vector3d(basis.perpendicularVelocity()).mul(sin / omega))
            .add(new Vector3d(basis.axisCrossPerpendicular()).mul((1.0 - cos) / omega));
      }
   }

   @NotNull
   public Vector3d velocityAt(double timeSeconds) {
      double time = Math.max(0.0, timeSeconds);
      if (!this.isHelix()) {
         return new Vector3d(this.originVelocity);
      } else {
         AirPredictedTrack.HelixBasis basis = this.helixBasis();
         double phase = basis.omega() * time;
         double sin = Math.sin(phase);
         double cos = Math.cos(phase);
         return new Vector3d(basis.parallelVelocity())
            .add(new Vector3d(basis.perpendicularVelocity()).mul(cos))
            .add(new Vector3d(basis.axisCrossPerpendicular()).mul(sin));
      }
   }

   @NotNull
   public Vector3d accelerationAt(double timeSeconds) {
      return !this.isHelix() ? new Vector3d() : new Vector3d(this.angularVelocity).cross(this.velocityAt(timeSeconds), new Vector3d());
   }

   @NotNull
   private AirPredictedTrack.HelixBasis helixBasis() {
      double omega = Math.sqrt(this.angularVelocity.lengthSquared());
      Vector3d axis = new Vector3d(this.angularVelocity).div(omega);
      Vector3d parallelVelocity = VecMath.projection(this.originVelocity, axis);
      Vector3d perpendicularVelocity = new Vector3d(this.originVelocity).sub(parallelVelocity);
      Vector3d axisCrossPerpendicular = axis.cross(perpendicularVelocity, new Vector3d());
      return new AirPredictedTrack.HelixBasis(axis, parallelVelocity, perpendicularVelocity, axisCrossPerpendicular, omega);
   }

   private static record HelixBasis(Vector3d axis, Vector3d parallelVelocity, Vector3d perpendicularVelocity, Vector3d axisCrossPerpendicular, double omega) {
   }
}
