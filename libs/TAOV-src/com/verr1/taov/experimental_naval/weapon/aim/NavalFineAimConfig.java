package com.verr1.taov.experimental_naval.weapon.aim;

public record NavalFineAimConfig(int maxIterations, double tolerance, double lambda, double h) {
   public NavalFineAimConfig(int maxIterations, double tolerance, double lambda, double h) {
      maxIterations = Math.max(1, maxIterations);
      tolerance = Math.max(1.0E-8, tolerance);
      lambda = Math.max(1.0E-8, lambda);
      h = Math.max(1.0E-8, h);
      this.maxIterations = maxIterations;
      this.tolerance = tolerance;
      this.lambda = lambda;
      this.h = h;
   }

   public static NavalFineAimConfig standard() {
      return new NavalFineAimConfig(20, 0.1, 0.1, 1.0E-6);
   }
}
