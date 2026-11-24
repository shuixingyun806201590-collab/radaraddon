package com.verr1.taov.index.datagen;

public enum VsMasses {
   public final String ID;
   public final double mass;

   private VsMasses(String ID, double mass) {
      this.ID = ID;
      this.mass = mass;
   }

   private VsMasses(String ID) {
      this.ID = ID;
      this.mass = 100.0;
   }
}
