package com.verr1.taov.experimental_ai.config;

public record AirPersistedConfig(String treeTypeId, AirTreeConfig values) {
   public AirPersistedConfig(String treeTypeId, AirTreeConfig values) {
      values = values == null ? new AirTreeConfig() : values.copy();
      this.treeTypeId = treeTypeId;
      this.values = values;
   }

   public AirPersistedConfig copy() {
      return new AirPersistedConfig(this.treeTypeId, this.values);
   }
}
