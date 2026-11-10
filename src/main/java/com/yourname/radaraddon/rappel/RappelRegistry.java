package com.yourname.radaraddon.rappel;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * RP-1 helicopter rappel: new ids only (block / item / block entity "rappel_anchor"); no entity, channel, packet or saved
 * key. Listed in the main tab by its leftovers. Top-level class.
 */
public final class RappelRegistry {
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Block> ANCHOR = BLOCKS.register("rappel_anchor", RappelAnchorBlock::new);
	public static final RegistryObject<Item> ANCHOR_ITEM = ITEMS.register("rappel_anchor",
			() -> new BlockItem(ANCHOR.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<RappelAnchorBlockEntity>> ANCHOR_BE = BES.register("rappel_anchor",
			() -> BlockEntityType.Builder.of(RappelAnchorBlockEntity::new, ANCHOR.get()).build(null));

	private RappelRegistry() {}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
	}
}
