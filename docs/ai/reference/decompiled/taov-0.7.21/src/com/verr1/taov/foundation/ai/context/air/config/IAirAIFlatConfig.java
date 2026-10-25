package com.verr1.taov.foundation.ai.context.air.config;

public interface IAirAIFlatConfig {
   boolean dive();

   void setDive(boolean var1);

   default double leaveDistance() {
      return 400.0;
   }

   default double closeFlatRate() {
      return 0.7;
   }

   default double closeDiveRate() {
      return 0.4;
   }

   default double leaveHeight() {
      return 50.0;
   }

   default double closeFlatHeight() {
      return 20.0;
   }

   default double closeDiveHeight() {
      return 70.0;
   }

   default double closeHeight() {
      return this.dive() ? this.closeDiveHeight() : this.closeFlatHeight();
   }

   default double closeRate() {
      return this.dive() ? this.closeDiveRate() : this.closeFlatRate();
   }

   default double finalHeight() {
      return 20.0;
   }
}
