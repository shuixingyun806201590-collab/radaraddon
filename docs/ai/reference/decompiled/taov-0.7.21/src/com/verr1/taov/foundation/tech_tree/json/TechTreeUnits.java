package com.verr1.taov.foundation.tech_tree.json;

import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class TechTreeUnits {
   private static Map<String, TechTree> trees = Map.of();

   static void set(Map<String, TechTree> loaded) {
      trees = Collections.unmodifiableMap(new HashMap<>(loaded));
   }

   public static Collection<TechTree> allTrees() {
      return trees.values();
   }

   public static Optional<TechTree> getTree(String treeId) {
      return Optional.ofNullable(trees.get(treeId));
   }

   public static Optional<AbstractTechUnit> get(String treeId, TechCoordinate coord) {
      return getTree(treeId).flatMap(t -> t.get(coord));
   }

   public static Optional<AbstractTechUnit> getByCoord(String treeId, int techLevel, int techIndex) {
      return getTree(treeId).flatMap(t -> t.get(new TechCoordinate(techLevel, techIndex)));
   }

   private TechTreeUnits() {
   }
}
