package com.yourname.radaraddon.limb;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * LIMB-1 mechanical limb: new ids only (blocks / items "limb_base", "limb_joint", block entity "limb_base"). The moving
 * segments reuse the flat crane's part entity and structure type (no new entity, channel, packet). Listed in the main tab
 * by its leftovers. Top-level class.
 */
public final class LimbRegistry {
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<Block> BASE = BLOCKS.register("limb_base", LimbBaseBlock::new);
	public static final RegistryObject<Block> JOINT = BLOCKS.register("limb_joint", LimbJointBlock::new);
	public static final RegistryObject<Item> BASE_ITEM = ITEMS.register("limb_base", () -> new BlockItem(BASE.get(), new Item.Properties()));
	public static final RegistryObject<Item> JOINT_ITEM = ITEMS.register("limb_joint", () -> new BlockItem(JOINT.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<LimbBaseBlockEntity>> BASE_BE = BES.register("limb_base",
			() -> BlockEntityType.Builder.of((pos, state) -> new LimbBaseBlockEntity(LimbRegistry.BASE_BE.get(), pos, state), BASE.get())
					.build(null));

	private LimbRegistry() {}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
	}
}
