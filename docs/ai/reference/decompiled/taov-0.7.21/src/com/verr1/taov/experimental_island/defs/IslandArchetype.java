package com.verr1.taov.experimental_island.defs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class IslandArchetype {
   private final String id;
   private final Set<String> startingBuildingDefinitions;
   private final Set<String> preferredBuildingTags;
   private final ExpansionGraph expansionGraph;
   private final Map<String, Double> modifiers;

   public IslandArchetype(
      String id, Set<String> startingBuildingDefinitions, Set<String> preferredBuildingTags, ExpansionGraph expansionGraph, Map<String, Double> modifiers
   ) {
      if (id != null && !id.isBlank()) {
         this.id = id;
         this.startingBuildingDefinitions = new LinkedHashSet<>(startingBuildingDefinitions == null ? Set.of() : startingBuildingDefinitions);
         this.preferredBuildingTags = new LinkedHashSet<>(preferredBuildingTags == null ? Set.of() : preferredBuildingTags);
         this.expansionGraph = expansionGraph == null ? new ExpansionGraph() : expansionGraph;
         this.modifiers = new LinkedHashMap<>(modifiers == null ? Map.of() : modifiers);
      } else {
         throw new IllegalArgumentException("id must not be blank");
      }
   }

   public String id() {
      return this.id;
   }

   public Set<String> startingBuildingDefinitions() {
      return Collections.unmodifiableSet(this.startingBuildingDefinitions);
   }

   public Set<String> preferredBuildingTags() {
      return Collections.unmodifiableSet(this.preferredBuildingTags);
   }

   public ExpansionGraph expansionGraph() {
      return this.expansionGraph;
   }

   public Map<String, Double> modifiers() {
      return Collections.unmodifiableMap(this.modifiers);
   }
}
