package com.verr1.taov.experimental_island.defs;

import java.util.Set;

public record ExpansionRule(String targetSlotId, Set<String> requiredSlotIds, int minimumIslandTier, double minimumDevelopment, Set<String> requiredBuildingTags) {
   public ExpansionRule(String targetSlotId, Set<String> requiredSlotIds, int minimumIslandTier, double minimumDevelopment, Set<String> requiredBuildingTags) {
      if (targetSlotId != null && !targetSlotId.isBlank()) {
         requiredSlotIds = Set.copyOf(requiredSlotIds == null ? Set.of() : requiredSlotIds);
         minimumIslandTier = Math.max(1, minimumIslandTier);
         minimumDevelopment = Math.max(0.0, minimumDevelopment);
         requiredBuildingTags = Set.copyOf(requiredBuildingTags == null ? Set.of() : requiredBuildingTags);
         this.targetSlotId = targetSlotId;
         this.requiredSlotIds = requiredSlotIds;
         this.minimumIslandTier = minimumIslandTier;
         this.minimumDevelopment = minimumDevelopment;
         this.requiredBuildingTags = requiredBuildingTags;
      } else {
         throw new IllegalArgumentException("targetSlotId must not be blank");
      }
   }
}
