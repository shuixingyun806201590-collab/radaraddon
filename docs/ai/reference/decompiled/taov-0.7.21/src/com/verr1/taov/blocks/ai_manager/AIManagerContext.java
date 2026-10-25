package com.verr1.taov.blocks.ai_manager;

public class AIManagerContext {
   public double currentBuoyancyFactor = 0.0;
   public double extraGravityFactor = 0.0;
   public double initialMass = 0.0;

   public void update(double buoyancyFactor, double extraGravityFactor) {
      this.currentBuoyancyFactor = buoyancyFactor;
      this.extraGravityFactor = extraGravityFactor;
   }

   public void updateInitMass(double mass) {
      this.initialMass = mass;
   }
}
