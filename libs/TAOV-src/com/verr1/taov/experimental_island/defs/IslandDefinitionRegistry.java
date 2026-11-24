package com.verr1.taov.experimental_island.defs;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class IslandDefinitionRegistry {
   private final Map<String, BuildingDefinition> buildings = new LinkedHashMap<>();
   private final Map<String, IslandArchetype> archetypes = new LinkedHashMap<>();

   public void registerBuilding(BuildingDefinition definition) {
      this.buildings.put(definition.id(), definition);
   }

   public Optional<BuildingDefinition> findBuilding(String id) {
      return Optional.ofNullable(this.buildings.get(id));
   }

   public Collection<BuildingDefinition> buildings() {
      return Collections.unmodifiableCollection(this.buildings.values());
   }

   public void registerArchetype(IslandArchetype archetype) {
      this.archetypes.put(archetype.id(), archetype);
   }

   public Optional<IslandArchetype> findArchetype(String id) {
      return Optional.ofNullable(this.archetypes.get(id));
   }

   public Collection<IslandArchetype> archetypes() {
      return Collections.unmodifiableCollection(this.archetypes.values());
   }
}
