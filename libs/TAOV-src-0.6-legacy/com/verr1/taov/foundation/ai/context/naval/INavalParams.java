package com.verr1.taov.foundation.ai.context.naval;

public interface INavalParams {
   double cruiseMaxVelocity();

   double cruiseMaxAngularVelocity();

   double cruiseMaxAcceleration();

   double cruiseMaxAngularAcceleration();

   double cruiseAccelerationRate();

   double cruiseAngularAccelerationRate();

   double fwdCoupleRatio();

   int pathSamples();

   double sideInflate();

   int clearanceInflate();

   int depthTolerant();

   double frontDistance();

   default double minDistanceToTarget() {
      return 50.0;
   }

   default double tryMinDistanceToTarget() {
      return 150.0;
   }

   default double tryMaxDistanceToTarget() {
      return 350.0;
   }

   default double safeCollideDistance() {
      return 100.0;
   }
}
