package com.verr1.taov.index;

import com.verr1.taov.foundation.tech_tree.AIConstructSpeedTechUnit;
import com.verr1.taov.foundation.tech_tree.AIStrengthBuffUnit;
import com.verr1.taov.foundation.tech_tree.AIUnitTechUnit;
import com.verr1.taov.foundation.tech_tree.AbstractTechUnit;
import com.verr1.taov.foundation.tech_tree.AdditionalAIDurationUnit;
import com.verr1.taov.foundation.tech_tree.MaxDeployTechUnit;
import com.verr1.taov.foundation.tech_tree.PurchaseableItemTechUnit;
import com.verr1.taov.foundation.tech_tree.TechCoordinate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TaovTechTypes {
   private static final Map<String, TaovTechTypes.TechUnitFactory> REGISTRY = new HashMap<>();
   private static boolean bootstrapped = false;

   public static void register(String id, TaovTechTypes.TechUnitFactory factory) {
      if (REGISTRY.containsKey(id)) {
         throw new IllegalStateException("Tech type already registered: " + id);
      } else {
         REGISTRY.put(id, factory);
      }
   }

   public static void bootstrap() {
      if (!bootstrapped) {
         bootstrapped = true;
         register(PurchaseableItemTechUnit.getId(), PurchaseableItemTechUnit::new);
         register(AIStrengthBuffUnit.getId(), AIStrengthBuffUnit::new);
         register(AIConstructSpeedTechUnit.getId(), AIConstructSpeedTechUnit::new);
         register(AIUnitTechUnit.getId(), AIUnitTechUnit::new);
         register(AdditionalAIDurationUnit.getId(), AdditionalAIDurationUnit::new);
         register(MaxDeployTechUnit.getId(), MaxDeployTechUnit::new);
      }
   }

   public static AbstractTechUnit create(String id, String name, TechCoordinate coord, int cost, List<TechCoordinate> prerequisites, int requiredLevel) {
      TaovTechTypes.TechUnitFactory factory = REGISTRY.get(id);
      if (factory == null) {
         throw new IllegalArgumentException("Unknown tech type: \"" + id + "\". Did you forget to register it in TaovTechTypes.bootstrap()?");
      } else {
         return factory.create(name, coord, cost, prerequisites, requiredLevel);
      }
   }

   private TaovTechTypes() {
   }

   @FunctionalInterface
   public interface TechUnitFactory {
      AbstractTechUnit create(String var1, TechCoordinate var2, int var3, List<TechCoordinate> var4, int var5);
   }
}
