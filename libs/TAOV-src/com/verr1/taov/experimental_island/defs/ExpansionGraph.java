package com.verr1.taov.experimental_island.defs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class ExpansionGraph {
   private final Map<String, ExpansionRule> rules = new LinkedHashMap<>();
   private final Map<String, Set<String>> adjacency = new LinkedHashMap<>();

   public void addRule(ExpansionRule rule) {
      this.rules.put(rule.targetSlotId(), rule);
      this.adjacency.computeIfAbsent(rule.targetSlotId(), ignored -> new LinkedHashSet<>());
   }

   public void link(String fromSlotId, String toSlotId) {
      this.adjacency.computeIfAbsent(fromSlotId, ignored -> new LinkedHashSet<>()).add(toSlotId);
      this.adjacency.computeIfAbsent(toSlotId, ignored -> new LinkedHashSet<>()).add(fromSlotId);
   }

   public Map<String, ExpansionRule> rules() {
      return Collections.unmodifiableMap(this.rules);
   }

   public Set<String> neighbors(String slotId) {
      return Collections.unmodifiableSet(this.adjacency.getOrDefault(slotId, Set.of()));
   }
}
