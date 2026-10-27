package com.yourname.radaraddon.ai.ship.core;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** SH-2 ship AI core: new ids only (radaraddon:ship_ai_core block, item, block entity). Top-level class. */
public final class ShipCoreRegistry {
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Block> CORE = BLOCKS.register("ship_ai_core", ShipCoreBlock::new);
	public static final RegistryObject<Item> CORE_ITEM = ITEMS.register("ship_ai_core", () -> new BlockItem(CORE.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<ShipCoreBlockEntity>> CORE_BE = BES.register("ship_ai_core",
			() -> BlockEntityType.Builder.of(ShipCoreBlockEntity::new, CORE.get()).build(null));

	private ShipCoreRegistry() {
	}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
		bus.addListener(ShipCoreRegistry::tab);
	}

	/** Listed in the fleet tab (blueprint builders place it; players have no use for it outside the campaign). */
	private static void tab(net.minecraftforge.event.BuildCreativeModeTabContentsEvent e) {
		if (e.getTabKey().equals(com.yourname.radaraddon.fleet.FleetRegistry.TAB.getKey())) e.accept(CORE_ITEM.get());
	}
}
