package com.verr1.taov.foundation.data.battles.battle_consequences;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class TaovBattleConsequences {
   private static final Map<String, Supplier<? extends AbstractBattleConsequence>> FACTORIES = new HashMap<>();
   private static boolean bootstrapped = false;

   private TaovBattleConsequences() {
   }

   public static void register(String id, Supplier<? extends AbstractBattleConsequence> factory) {
      FACTORIES.put(id, factory);
   }

   public static void bootstrap() {
      if (!bootstrapped) {
         bootstrapped = true;
         register(EmeraldChequeBattleConsequence.getId(), EmeraldChequeBattleConsequence::new);
         register(LootBattleConsequence.getId(), LootBattleConsequence::new);
         register(BuildingDestructionBattleConsequence.getId(), BuildingDestructionBattleConsequence::new);
         register(BuildingBoostBattleConsequence.getId(), BuildingBoostBattleConsequence::new);
         register(IslandLevelDropBattleConsequence.getId(), IslandLevelDropBattleConsequence::new);
         register(FactionPropertyDropBattleConsequence.getId(), FactionPropertyDropBattleConsequence::new);
         register(FactionPropertyBoostBattleConsequence.getId(), FactionPropertyBoostBattleConsequence::new);
         register(ResearchPointBattleConsequence.getId(), ResearchPointBattleConsequence::new);
         register(CargoSalvageBattleConsequence.getId(), CargoSalvageBattleConsequence::new);
         register(WorldPropertiesBattleConsequence.getId(), WorldPropertiesBattleConsequence::new);
         register(IslandIndependentBattleConsequence.getId(), IslandIndependentBattleConsequence::new);
         register(IslandTransferBattleConsequence.getId(), IslandTransferBattleConsequence::new);
         register(SafespotDestructionBattleConsequence.getId(), SafespotDestructionBattleConsequence::new);
         register(SafespotShrinkBattleConsequence.getId(), SafespotShrinkBattleConsequence::new);
         register(OriginateFactionBattleConsequence.getId(), OriginateFactionBattleConsequence::new);
      }
   }

   public static AbstractBattleConsequence create(String id) {
      Supplier<? extends AbstractBattleConsequence> f = FACTORIES.get(id);
      if (f == null) {
         throw new IllegalArgumentException("Unknown battle consequence type: " + id);
      } else {
         return f.get();
      }
   }
}
