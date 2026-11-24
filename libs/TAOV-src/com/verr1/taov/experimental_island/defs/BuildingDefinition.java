package com.verr1.taov.experimental_island.defs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class BuildingDefinition {
   private final String id;
   private final Set<String> tags;
   private final String handlerId;
   private final Set<String> allowedPlotTags;
   private final List<BlueprintReference> blueprintStages;
   private final int minimumStartingLevel;
   private final int maximumStartingLevel;
   private final int maxLevel;
   private final Map<String, Double> maintenanceCosts;
   private final Map<String, Double> repairCosts;
   private final Map<String, Double> constructionCosts;

   public BuildingDefinition(
      String id,
      Set<String> tags,
      String handlerId,
      Set<String> allowedPlotTags,
      List<BlueprintReference> blueprintStages,
      int minimumStartingLevel,
      int maximumStartingLevel,
      int maxLevel,
      Map<String, Double> maintenanceCosts,
      Map<String, Double> repairCosts,
      Map<String, Double> constructionCosts
   ) {
      if (id == null || id.isBlank()) {
         throw new IllegalArgumentException("id must not be blank");
      } else if (handlerId != null && !handlerId.isBlank()) {
         this.id = id;
         this.tags = new LinkedHashSet<>(tags == null ? Set.of() : tags);
         this.handlerId = handlerId;
         this.allowedPlotTags = new LinkedHashSet<>(allowedPlotTags == null ? Set.of() : allowedPlotTags);
         this.blueprintStages = List.copyOf(blueprintStages == null ? List.of() : blueprintStages);
         this.minimumStartingLevel = Math.max(0, minimumStartingLevel);
         this.maximumStartingLevel = Math.max(this.minimumStartingLevel, maximumStartingLevel);
         this.maxLevel = Math.max(1, maxLevel);
         this.maintenanceCosts = new LinkedHashMap<>(maintenanceCosts == null ? Map.of() : maintenanceCosts);
         this.repairCosts = new LinkedHashMap<>(repairCosts == null ? Map.of() : repairCosts);
         this.constructionCosts = new LinkedHashMap<>(constructionCosts == null ? Map.of() : constructionCosts);
      } else {
         throw new IllegalArgumentException("handlerId must not be blank");
      }
   }

   public String id() {
      return this.id;
   }

   public Set<String> tags() {
      return Collections.unmodifiableSet(this.tags);
   }

   public String handlerId() {
      return this.handlerId;
   }

   public Set<String> allowedPlotTags() {
      return Collections.unmodifiableSet(this.allowedPlotTags);
   }

   public List<BlueprintReference> blueprintStages() {
      return this.blueprintStages;
   }

   public int maxLevel() {
      return this.maxLevel;
   }

   public int minimumStartingLevel() {
      return this.minimumStartingLevel;
   }

   public int maximumStartingLevel() {
      return this.maximumStartingLevel;
   }

   public Map<String, Double> maintenanceCosts() {
      return Collections.unmodifiableMap(this.maintenanceCosts);
   }

   public Map<String, Double> repairCosts() {
      return Collections.unmodifiableMap(this.repairCosts);
   }

   public Map<String, Double> constructionCosts() {
      return Collections.unmodifiableMap(this.constructionCosts);
   }

   public Optional<BlueprintReference> blueprintForLevel(int level) {
      BlueprintReference selected = null;

      for (BlueprintReference reference : this.blueprintStages) {
         if (reference.stageIndex() <= level && (selected == null || reference.stageIndex() > selected.stageIndex())) {
            selected = reference;
         }
      }

      return Optional.ofNullable(selected);
   }

   public boolean allowsAnyPlotTag(Set<String> plotTags) {
      Objects.requireNonNull(plotTags);
      if (this.allowedPlotTags.isEmpty()) {
         return true;
      } else {
         for (String plotTag : plotTags) {
            if (this.allowedPlotTags.contains(plotTag)) {
               return true;
            }
         }

         return false;
      }
   }
}
