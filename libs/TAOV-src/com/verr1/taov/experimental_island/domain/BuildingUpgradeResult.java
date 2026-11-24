package com.verr1.taov.experimental_island.domain;

public record BuildingUpgradeResult(int oldLevel, int newLevel) {
   public boolean leveledUp() {
      return this.newLevel > this.oldLevel;
   }

   public static BuildingUpgradeResult unchanged(int level) {
      return new BuildingUpgradeResult(level, level);
   }
}
