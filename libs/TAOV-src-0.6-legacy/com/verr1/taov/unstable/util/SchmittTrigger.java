package com.verr1.taov.unstable.util;

public class SchmittTrigger {
   private double min;
   private double max;
   private boolean state;

   public SchmittTrigger(double min, double max) {
      this.min = min;
      this.max = max;
   }

   public boolean update(double value) {
      if (value > this.max) {
         this.state = true;
      } else if (value < this.min) {
         this.state = false;
      }

      return this.state;
   }

   public boolean peek() {
      return this.state;
   }

   public double min() {
      return this.min;
   }

   public double max() {
      return this.max;
   }

   public void setMax(double max) {
      this.max = max;
   }

   public void setMin(double min) {
      this.min = min;
   }
}
