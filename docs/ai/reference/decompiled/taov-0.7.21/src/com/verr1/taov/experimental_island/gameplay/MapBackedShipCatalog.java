package com.verr1.taov.experimental_island.gameplay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

public final class MapBackedShipCatalog implements ShipCatalog {
   private final Map<String, ShipTemplate> templates = new LinkedHashMap<>();
   private final Map<String, List<String>> archetypePools = new LinkedHashMap<>();

   public void register(ShipTemplate template, String archetypeId) {
      this.templates.put(template.id(), template);
      this.archetypePools.computeIfAbsent(archetypeId, ignored -> new ArrayList<>()).add(template.id());
   }

   @Override
   public Optional<ShipTemplate> find(String id) {
      return Optional.ofNullable(this.templates.get(id));
   }

   @Override
   public List<ShipTemplate> forArchetype(String archetypeId) {
      List<String> ids = this.archetypePools.getOrDefault(archetypeId, List.of());
      List<ShipTemplate> result = new ArrayList<>();

      for (String id : ids) {
         ShipTemplate template = this.templates.get(id);
         if (template != null) {
            result.add(template);
         }
      }

      return List.copyOf(result);
   }

   @Override
   public Optional<ShipTemplate> pickForConstruction(String archetypeId, int minimumStrength, int maximumStrength) {
      List<ShipTemplate> filtered = new ArrayList<>();

      for (ShipTemplate template : this.forArchetype(archetypeId)) {
         if (template.strength() >= minimumStrength && template.strength() <= maximumStrength) {
            filtered.add(template);
         }
      }

      if (filtered.isEmpty()) {
         return Optional.empty();
      } else {
         int totalWeight = 0;

         for (ShipTemplate templatex : filtered) {
            totalWeight += Math.max(1, templatex.weight());
         }

         int rolled = ThreadLocalRandom.current().nextInt(totalWeight);
         int accumulated = 0;

         for (ShipTemplate templatex : filtered) {
            accumulated += Math.max(1, templatex.weight());
            if (rolled < accumulated) {
               return Optional.of(templatex);
            }
         }

         return Optional.of(filtered.get(filtered.size() - 1));
      }
   }
}
