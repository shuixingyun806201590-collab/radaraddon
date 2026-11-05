package com.yourname.radaraddon.ai.ground.core;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** GV-1 地面 AI 核心：只加新 id（{@code radaraddon:ground_ai_core} 方块、物品、方块实体），同 SH-2 舰船核心的注册法。顶层类。 */
public final class GroundCoreRegistry {
	public static final String ID = "ground_ai_core";
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Block> CORE = BLOCKS.register(ID, GroundCoreBlock::new);
	public static final RegistryObject<Item> CORE_ITEM = ITEMS.register(ID, () -> new BlockItem(CORE.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<GroundCoreBlockEntity>> CORE_BE = BES.register(ID,
			() -> BlockEntityType.Builder.of(GroundCoreBlockEntity::new, CORE.get()).build(null));

	private GroundCoreRegistry() {
	}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
		bus.addListener(GroundCoreRegistry::tab);
	}

	/** 放在舰队标签页（同舰船核心：蓝图搭建用，战役外玩家用不上）。 */
	private static void tab(net.minecraftforge.event.BuildCreativeModeTabContentsEvent e) {
		if (e.getTabKey().equals(com.yourname.radaraddon.fleet.FleetRegistry.TAB.getKey())) e.accept(CORE_ITEM.get());
	}
}
