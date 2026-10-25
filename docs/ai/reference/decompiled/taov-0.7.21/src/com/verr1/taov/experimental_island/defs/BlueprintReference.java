package com.verr1.taov.experimental_island.defs;

public record BlueprintReference(String blueprintId, int stageIndex) {
   public BlueprintReference(String blueprintId, int stageIndex) {
      if (blueprintId != null && !blueprintId.isBlank()) {
         stageIndex = Math.max(0, stageIndex);
         this.blueprintId = blueprintId;
         this.stageIndex = stageIndex;
      } else {
         throw new IllegalArgumentException("blueprintId must not be blank");
      }
   }
}
