package com.verr1.taov.index.blocks;

import com.tterrag.registrate.util.entry.BlockEntityEntry;
import com.tterrag.registrate.util.nullness.NonNullSupplier;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.experimental_island.IslandRegisteredBindingBlockEntity;
import com.verr1.taov.blocks.experimental_island.core.IslandCoreBlockEntity;

public class TaovExperimentalIslandBlockEntities {
   public static final BlockEntityEntry<IslandCoreBlockEntity> EXPERIMENTAL_ISLAND_CORE = TaovMod.REGISTRATE
      .blockEntity("island_core", IslandCoreBlockEntity::new)
      .validBlock(TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_CORE)
      .register();
   public static final BlockEntityEntry<IslandRegisteredBindingBlockEntity> EXPERIMENTAL_ISLAND_BINDING = TaovMod.REGISTRATE
      .blockEntity("experimental_island_binding", IslandRegisteredBindingBlockEntity::new)
      .validBlocks(
         new NonNullSupplier[]{
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_FACTORY_BINDING,
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_ARSENAL_BINDING,
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_HARBOR_BINDING,
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_SHIPYARD_BINDING,
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_AIRPORT_BINDING,
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_BARRACK_BINDING,
            TaovExperimentalIslandBlocks.EXPERIMENTAL_ISLAND_TRADE_CENTER_BINDING
         }
      )
      .register();

   public static void register() {
   }
}
