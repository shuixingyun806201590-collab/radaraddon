package com.verr1.taov.experimental_island.domain;

public enum ProjectionJobKind {
   BOOTSTRAP,
   CONSTRUCTION,
   APPEARANCE_UPGRADE,
   REPAIR;

   public boolean countsAsConstruction() {
      return this != REPAIR;
   }

   public boolean countsAsRepair() {
      return this == REPAIR;
   }
}
