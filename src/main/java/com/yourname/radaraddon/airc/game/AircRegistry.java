package com.yourname.radaraddon.airc.game;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** AIRC: the air chambers' own blocks. New ids only: block and item "airc_pump"; the main creative tab lists leftover items. */
public final class AircRegistry {
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final RegistryObject<Block> PUMP = BLOCKS.register("airc_pump", AircPumpBlock::new);
	public static final RegistryObject<Item> PUMP_ITEM = ITEMS.register("airc_pump", () -> new BlockItem(PUMP.get(), new Item.Properties()));

	private AircRegistry() {}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
	}
}
