package com.verr1.taov.experimental.decide.tree;

import com.verr1.taov.experimental.decide.tree.factories.BasicAltitudeGuardTreeFactory;
import com.verr1.taov.experimental.decide.tree.factories.IdleCruiseTreeFactory;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class AirBehaviorTreeRegistry {
   public static final String DEFAULT_TYPE = "basic_altitude_guard";
   private static final Map<String, AirBehaviorTreeFactory> REGISTRY = new LinkedHashMap<>();

   private AirBehaviorTreeRegistry() {
   }

   public static void register(AirBehaviorTreeFactory factory) {
      REGISTRY.put(factory.typeId(), factory);
   }

   public static AirBehaviorTreeFactory resolve(String typeId) {
      AirBehaviorTreeFactory fallback = REGISTRY.get("basic_altitude_guard");
      return typeId != null && !typeId.isBlank() ? REGISTRY.getOrDefault(typeId, fallback) : fallback;
   }

   public static Map<String, AirBehaviorTreeFactory> view() {
      return Collections.unmodifiableMap(REGISTRY);
   }

   static {
      register(new BasicAltitudeGuardTreeFactory());
      register(new IdleCruiseTreeFactory());
   }
}
