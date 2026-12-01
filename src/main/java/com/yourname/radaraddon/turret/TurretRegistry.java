package com.yourname.radaraddon.turret;

import com.simibubi.create.AllInteractionBehaviours;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * PL-023 turret loader: new ids only (blocks / items / block entities "turret_ring", "turret_trunnion"). The turning turret reuses the flat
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

	/** P2: the gun trunnion (our own low cannon mount; new ids). */
	public static final RegistryObject<Block> TRUNNION = BLOCKS.register("turret_trunnion", TurretTrunnionBlock::new);
	public static final RegistryObject<Item> TRUNNION_ITEM = ITEMS.register("turret_trunnion", () -> new BlockItem(TRUNNION.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<TurretTrunnionBlockEntity>> TRUNNION_BE = BES.register("turret_trunnion",
			() -> BlockEntityType.Builder.of((pos, state) -> new TurretTrunnionBlockEntity(TurretRegistry.TRUNNION_BE.get(), pos, state), TRUNNION.get())
					.build(null));
	/**
	 * P1b: our functional blocks that stay real blocks on an active turret ({@link TurretFrames}). Only blocks whose own
	 * code maps through TurretFrames belong here.
	 */
	public static final TagKey<Block> LIVE = BlockTags.create(new ResourceLocation("radaraddon", "turret_live"));
	/** Items whose {@code useOn} is passed on to a live block of an active turret (gun sights that attach to a trunnion); nothing else is. */
	public static final TagKey<net.minecraft.world.item.Item> LIVE_USE = net.minecraft.tags.ItemTags.create(new ResourceLocation("radaraddon", "turret_live_use"));

	/**
	 * P2: a live block with a block model sets this while a turret carries it, so its model is not drawn at the built
	 * cell (the stand-in in the turret part, without it, is what is seen). Blocks drawn by a block entity renderer turn
	 * themselves ({@link TurretFrames#renderTurn}) and need no such property.
	 */
	/** P2b: the paint of a trunnion's fixed carriage (default {@link TurretPaint#TAN}). */
	public static final net.minecraft.world.level.block.state.properties.EnumProperty<TurretPaint> PAINT =
			net.minecraft.world.level.block.state.properties.EnumProperty.create("paint", TurretPaint.class);
	/** A gun trunnion's support arm for a sight block beside its gun (default none; appended, old saves read none). */
	public static final net.minecraft.world.level.block.state.properties.EnumProperty<TurretSupport> SUPPORT =
			net.minecraft.world.level.block.state.properties.EnumProperty.create("support", TurretSupport.class);
	/**
	 * The support arm holds the sight from the side (user 11-19: the tray under the sight cut through the gunner sitting
	 * below it): set when a seat stands under the sight. Default false; appended, old saves read false.
	 */
	public static final net.minecraft.world.level.block.state.properties.BooleanProperty SUPPORT_SIDE =
			net.minecraft.world.level.block.state.properties.BooleanProperty.create("support_side");
	/** Blocks someone sits in: under a sight, the trunnion's support arm keeps out of the space above them. */
	public static final TagKey<Block> CREW_SPACE = BlockTags.create(new ResourceLocation("radaraddon", "turret_crew_space"));
	/** Blocks a trunnion holds up with its support arm when they stand beside its gun (the modern gun sight). */
	public static final TagKey<Block> SCOPE_REST = BlockTags.create(new ResourceLocation("radaraddon", "turret_scope_rest"));
	public static final net.minecraft.world.level.block.state.properties.BooleanProperty CARRIED =
			net.minecraft.world.level.block.state.properties.BooleanProperty.create("carried");

    public static final RegistryObject<Block> ELEVATION = BLOCKS.register("turret_elevation", TurretElevationBlock::new);
    public static final RegistryObject<Item> ELEVATION_ITEM = ITEMS.register("turret_elevation", () -> new BlockItem(ELEVATION.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<TurretElevationBlockEntity>> ELEVATION_BE = BES.register("turret_elevation", () -> BlockEntityType.Builder.of(TurretElevationBlockEntity::new, ELEVATION.get()).build(null));

	private TurretRegistry() {}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
		bus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() -> AllInteractionBehaviours
				.registerBehaviourProvider(state -> state.is(LIVE) ? TurretLiveInteraction.INSTANCE : null)));
	}
}
