package com.verr1.taov.index.blocks;

import com.simibubi.create.foundation.data.BlockStateGen;
import com.simibubi.create.foundation.data.ModelGen;
import com.simibubi.create.foundation.data.SharedProperties;
import com.tterrag.registrate.builders.BlockBuilder;
import com.tterrag.registrate.util.entry.BlockEntry;
import com.verr1.taov.TaovMod;
import com.verr1.taov.blocks.experimental_island.IslandBindingBlock;
import com.verr1.taov.blocks.experimental_island.core.IslandCoreBlock;
import com.verr1.taov.index.TaovTabs;
import com.verr1.taov.items.TaovGenericBlockItem;
import net.minecraft.world.level.material.MapColor;

public class TaovExperimentalIslandBlocks {
   public static final BlockEntry<IslandCoreBlock> EXPERIMENTAL_ISLAND_CORE = ((BlockBuilder)TaovMod.REGISTRATE
         .block("island_core", IslandCoreBlock::new)
         .initialProperties(SharedProperties::stone)
         .properties(p -> p.m_60913_(6.0F, 18.0F).m_60955_().m_284180_(MapColor.f_283819_))
         .blockstate(BlockStateGen.horizontalBlockProvider(true))
         .item(TaovGenericBlockItem::new)
         .transform(ModelGen.customItemModel()))
      .register();
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_FACTORY_BINDING = bindingBlock("island_factory_binding", "taov:factory");
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_ARSENAL_BINDING = bindingBlock("island_arsenal_binding", "taov:arsenal");
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_HARBOR_BINDING = bindingBlock("island_harbor_binding", "taov:harbor");
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_SHIPYARD_BINDING = bindingBlock("island_shipyard_binding", "taov:shipyard");
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_AIRPORT_BINDING = bindingBlock("island_airport_binding", "taov:airport");
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_BARRACK_BINDING = bindingBlock("island_barrack_binding", "taov:barrack");
   public static final BlockEntry<IslandBindingBlock> EXPERIMENTAL_ISLAND_TRADE_CENTER_BINDING = bindingBlock(
      "island_trade_center_binding", "taov:trade_center"
   );

   private static BlockEntry<IslandBindingBlock> bindingBlock(String id, String definitionId) {
      return ((BlockBuilder)TaovMod.REGISTRATE
            .block(id, properties -> new IslandBindingBlock(properties, definitionId))
            .initialProperties(SharedProperties::stone)
            .properties(p -> p.m_60913_(6.0F, 18.0F).m_284180_(MapColor.f_283819_))
            .blockstate(BlockStateGen.horizontalBlockProvider(true))
            .item(TaovGenericBlockItem::new)
            .transform(ModelGen.customItemModel()))
         .register();
   }

   public static void register() {
   }

   static {
      TaovMod.REGISTRATE.setCreativeTab(TaovTabs.EXPERIMENTAL_ISLAND);
   }
}
