package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.damage.LimbDebrisEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * LIMB-1 / LIMB-2 mechanical limb: new ids only (blocks / items "limb_base", "limb_joint", "limb_joint_2", "limb_joint_3",
 * "limb_joint_5", block entity "limb_base"). The moving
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
	/** LIMB-2: 2x2, 3x3, 5x5 hinges (new ids). */
	public static final RegistryObject<Block> JOINT_2 = BLOCKS.register("limb_joint_2", LimbHinge2Block::new);
	public static final RegistryObject<Block> JOINT_3 = BLOCKS.register("limb_joint_3", LimbHinge3Block::new);
	public static final RegistryObject<Block> JOINT_5 = BLOCKS.register("limb_joint_5", LimbHinge5Block::new);
	public static final RegistryObject<Item> JOINT_2_ITEM = ITEMS.register("limb_joint_2", () -> new BlockItem(JOINT_2.get(), new Item.Properties()));
	public static final RegistryObject<Item> JOINT_3_ITEM = ITEMS.register("limb_joint_3", () -> new BlockItem(JOINT_3.get(), new Item.Properties()));
	public static final RegistryObject<Item> JOINT_5_ITEM = ITEMS.register("limb_joint_5", () -> new BlockItem(JOINT_5.get(), new Item.Properties()));
	/** R3e: the wide-angle joint (1x1, pitch to LimbKinematics#PITCH_WIDE - R3h one way, its bend state; new id). */
	public static final RegistryObject<Block> JOINT_WIDE = BLOCKS.register("limb_joint_wide", LimbWideJointBlock::new);
	public static final RegistryObject<Item> JOINT_WIDE_ITEM = ITEMS.register("limb_joint_wide", () -> new BlockItem(JOINT_WIDE.get(), new Item.Properties()));
	// LIMB-10: the four-blade claw (a limb's tip: the limb assembles as a tentacle)
	public static final RegistryObject<Block> CLAW = BLOCKS.register("limb_claw", LimbClawBlock::new);
	public static final RegistryObject<Item> CLAW_ITEM = ITEMS.register("limb_claw", () -> new BlockItem(CLAW.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<LimbBaseBlockEntity>> BASE_BE = BES.register("limb_base",
			() -> BlockEntityType.Builder.of((pos, state) -> new LimbBaseBlockEntity(LimbRegistry.BASE_BE.get(), pos, state), BASE.get())
					.build(null));
	// LIMB-11: the limb control station (block, item, block entity, menu) and its control helmet (new ids only)
	public static final RegistryObject<Block> STATION = BLOCKS.register("limb_station", LimbStationBlock::new);
	public static final RegistryObject<Item> STATION_ITEM = ITEMS.register("limb_station", () -> new BlockItem(STATION.get(), new Item.Properties()));
	public static final RegistryObject<Item> HELMET = ITEMS.register("limb_helmet", LimbHelmetItem::new);
	public static final RegistryObject<BlockEntityType<LimbStationBlockEntity>> STATION_BE = BES.register("limb_station",
			() -> BlockEntityType.Builder.of(LimbStationBlockEntity::new, STATION.get()).build(null));
	public static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, "radaraddon");
	public static final RegistryObject<net.minecraft.world.inventory.MenuType<LimbStationMenu>> STATION_MENU = MENUS.register("limb_station",
			() -> net.minecraftforge.common.extensions.IForgeMenuType.create((id, inv, buf) -> new LimbStationMenu(id, inv, buf.readBlockPos())));
	// LIMB-4: broken-off leg parts falling to the ground (new id; not saved, no drops)
	public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
	public static final RegistryObject<EntityType<LimbDebrisEntity>> DEBRIS = ENTITIES.register("limb_debris",
			() -> EntityType.Builder.<LimbDebrisEntity>of(LimbDebrisEntity::new, MobCategory.MISC).sized(1.0F, 1.0F).clientTrackingRange(8)
					.updateInterval(1).build("radaraddon:limb_debris"));

	private LimbRegistry() {}

	public static void register(IEventBus bus) {
		BionicSounds.register();
		StalkerSounds.SOUNDS.register(bus);
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
		ENTITIES.register(bus);   // LIMB-4
		MENUS.register(bus);   // LIMB-11
		bus.addListener(LimbSegmentEdit::commonSetup);   // LIMB-8: a wrench on a joint of the moving leg
	}
}
