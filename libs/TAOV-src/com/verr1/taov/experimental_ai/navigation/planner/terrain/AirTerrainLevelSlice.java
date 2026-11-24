package com.verr1.taov.experimental_ai.navigation.planner.terrain;

public record AirTerrainLevelSlice(AirTerrainWindow window, int levelId) {
   public double altitude() {
      return this.window.levelY(this.levelId);
   }

   public boolean isFlyable(double worldX, double worldZ) {
      return this.window.isFlyable(this.levelId, worldX, worldZ);
   }

   public double clearanceAt(double worldX, double worldZ) {
      return this.window.clearanceAt(this.levelId, worldX, worldZ);
   }
}
