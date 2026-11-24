package com.verr1.taov.experimental_ai.decision.tree;

import com.verr1.taov.experimental_ai.decision.tree.factories.AdaptiveFlatBouncerCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.AdaptiveFlatTorpedoCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.BasicBombCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.DiveBombCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.DiveRocketCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.DogfightAttackLoiterTestTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.DogfightCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.DogfightDefenseLoiterTestTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.DogfightRepositionLoiterTestTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.FlatBallisticPursuitCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.FlatBombCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.FlatBouncerCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.FlatRocketCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.FlatRocketPursuitCycleTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.factories.FlatTorpedoCycleTreeFactory;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AirBehaviorTreeRegistry {
   public static final String DEFAULT_TYPE = "basic_bomb_cycle";
   private static final Map<String, AirBehaviorTreeFactory> REGISTRY = new LinkedHashMap<>();

   private AirBehaviorTreeRegistry() {
   }

   public static void register(AirBehaviorTreeFactory factory) {
      REGISTRY.put(factory.typeId(), factory);
   }

   public static AirBehaviorTreeFactory resolve(String typeId) {
      AirBehaviorTreeFactory fallback = REGISTRY.get("basic_bomb_cycle");
      return typeId != null && !typeId.isBlank() ? REGISTRY.getOrDefault(typeId, fallback) : fallback;
   }

   public static Map<String, AirBehaviorTreeFactory> view() {
      return Collections.unmodifiableMap(REGISTRY);
   }

   static {
      register(new BasicBombCycleTreeFactory());
      register(new FlatBombCycleTreeFactory());
      register(new DiveBombCycleTreeFactory());
      register(new FlatRocketCycleTreeFactory());
      register(new DiveRocketCycleTreeFactory());
      register(new FlatTorpedoCycleTreeFactory());
      register(new AdaptiveFlatTorpedoCycleTreeFactory());
      register(new FlatBouncerCycleTreeFactory());
      register(new AdaptiveFlatBouncerCycleTreeFactory());
      register(new FlatRocketPursuitCycleTreeFactory());
      register(new FlatBallisticPursuitCycleTreeFactory());
      register(new DogfightCycleTreeFactory());
      register(new DogfightAttackLoiterTestTreeFactory());
      register(new DogfightDefenseLoiterTestTreeFactory());
      register(new DogfightRepositionLoiterTestTreeFactory());
   }
}
