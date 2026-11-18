package com.yourname.radaraddon.turret;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * PL-023 turret loader: new ids only (block / item / block entity "turret_ring"). The turning turret reuses the flat
 * crane's part entity and structure type (no new entity, channel or packet). Top-level class.
 */
public final class TurretRegistry {
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Block> RING = BLOCKS.register("turret_ring", TurretRingBlock::new);
	public static final RegistryObject<Item> RING_ITEM = ITEMS.register("turret_ring", () -> new BlockItem(RING.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<TurretRingBlockEntity>> RING_BE = BES.register("turret_ring",
			() -> BlockEntityType.Builder.of((pos, state) -> new TurretRingBlockEntity(TurretRegistry.RING_BE.get(), pos, state), RING.get())
					.build(null));

	private TurretRegistry() {}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
	}
}
