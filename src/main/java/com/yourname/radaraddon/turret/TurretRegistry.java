package com.yourname.radaraddon.turret;

import com.simibubi.create.AllInteractionBehaviours;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
 * Turret ring registry: registers the 16 multi-size hollow horizontal turret rings
 * ({@code 2x2..5x5} x {@code half/full} x {@code green/tan}) + companion {@code turret_ring_part},
 * while keeping legacy ids registered for old-world safety (hidden from creative tabs).
 */
public final class TurretRegistry {
    public static boolean isLiveBlock(net.minecraft.world.level.block.state.BlockState state){
        return state.is(LIVE) || state.getBlock() instanceof com.yourname.radaraddon.bread.block.BreadHmgBlock;
    }
	public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
	public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
	public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");

	/** Legacy 1x1 ring id kept for existing worlds (hidden from creative tabs). */
	public static final RegistryObject<Block> RING = BLOCKS.register("turret_ring", () -> new TurretRingBlock(1, false));
	public static final RegistryObject<Item> RING_ITEM = ITEMS.register("turret_ring", () -> new BlockItem(RING.get(), new Item.Properties()));

	/** Multi-size hollow horizontal turret rings (2x2, 3x3, 4x4, 5x5 x half/full x green/tan). */
	public static final List<RegistryObject<Block>> MULTI_RINGS;
	public static final List<RegistryObject<Item>> MULTI_RING_ITEMS;
	public static final List<RegistryObject<Block>> ROTOR_RINGS;
	public static final List<RegistryObject<Item>> ROTOR_RING_ITEMS;

	static {
		List<RegistryObject<Block>> ringBlocks = new ArrayList<>(16);
		List<RegistryObject<Item>> ringItems = new ArrayList<>(16);
		for (int size : TurretRingSpec.SIZES) {
			for (boolean half : new boolean[] {true, false}) {
				String style = half ? "half" : "full";
				for (String paint : new String[] {"green", "tan"}) {
					String id = "turret_ring_" + size + "x" + size + "_" + style + "_" + paint;
					int s = size;
					boolean h = half;
					RegistryObject<Block> blk = BLOCKS.register(id, () -> new TurretRingBlock(s, h));
					RegistryObject<Item> itm = ITEMS.register(id, () -> new BlockItem(blk.get(), new Item.Properties()));
					ringBlocks.add(blk);
					ringItems.add(itm);
				}
			}
		}
		MULTI_RINGS = Collections.unmodifiableList(ringBlocks);
		MULTI_RING_ITEMS = Collections.unmodifiableList(ringItems);

		List<RegistryObject<Block>> rotorBlocks = new ArrayList<>();
		List<RegistryObject<Item>> rotorItems = new ArrayList<>();
		for (int size : TurretRingSpec.SIZES) {
			String id = "turret_rotor_" + size + "x" + size;
			int s = size;
			RegistryObject<Block> blk = BLOCKS.register(id, () -> new TurretRotorBlock(s));
			RegistryObject<Item> itm = ITEMS.register(id, () -> new BlockItem(blk.get(), new Item.Properties()));
			rotorBlocks.add(blk);
			rotorItems.add(itm);
		}
		ROTOR_RINGS = Collections.unmodifiableList(rotorBlocks);
		ROTOR_RING_ITEMS = Collections.unmodifiableList(rotorItems);
	}

	/** Invisible companion block occupying the other N*N-1 cells of a multi-size turret ring. */
	public static final RegistryObject<Block> RING_PART = BLOCKS.register("turret_ring_part", TurretRingPartBlock::new);
	public static final RegistryObject<BlockEntityType<TurretRingPartBlockEntity>> RING_PART_BE = BES.register("turret_ring_part",
			() -> BlockEntityType.Builder.of(TurretRingPartBlockEntity::new, RING_PART.get()).build(null));
	public static final RegistryObject<BlockEntityType<TurretRotorBlockEntity>> ROTOR_BE = BES.register("turret_rotor", () -> {
		Block[] valid = new Block[ROTOR_RINGS.size()];
		for (int i = 0; i < ROTOR_RINGS.size(); i++) {
			valid[i] = ROTOR_RINGS.get(i).get();
		}
		return BlockEntityType.Builder.of(TurretRotorBlockEntity::new, valid).build(null);
	});

	public static final RegistryObject<BlockEntityType<TurretRingBlockEntity>> RING_BE = BES.register("turret_ring", () -> {
		Block[] valid = new Block[1 + MULTI_RINGS.size()];
		valid[0] = RING.get();
		for (int i = 0; i < MULTI_RINGS.size(); i++) {
			valid[i + 1] = MULTI_RINGS.get(i).get();
		}
		return BlockEntityType.Builder.of(
				(pos, state) -> new TurretRingBlockEntity(TurretRegistry.RING_BE.get(), pos, state), valid).build(null);
	});

	/** Deprecated legacy trunnion (kept registered for old-world safety; hidden from creative tabs). */
	public static final RegistryObject<Item> GROUP_TOOL=ITEMS.register("turret_group_tool",TurretGroupTool::new);
    public static final RegistryObject<Block> TRUNNION = BLOCKS.register("turret_trunnion", TurretTrunnionBlock::new);
	public static final RegistryObject<Item> TRUNNION_ITEM = ITEMS.register("turret_trunnion", () -> new BlockItem(TRUNNION.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<TurretTrunnionBlockEntity>> TRUNNION_BE = BES.register("turret_trunnion",
			() -> BlockEntityType.Builder.of((pos, state) -> new TurretTrunnionBlockEntity(TurretRegistry.TRUNNION_BE.get(), pos, state), TRUNNION.get())
					.build(null));

	/** Functional blocks that stay real blocks on an active turret ({@link TurretFrames}). */
	public static final TagKey<Block> LIVE = BlockTags.create(new ResourceLocation("radaraddon", "turret_live"));
	public static final TagKey<net.minecraft.world.item.Item> LIVE_USE = net.minecraft.tags.ItemTags.create(new ResourceLocation("radaraddon", "turret_live_use"));

	public static final net.minecraft.world.level.block.state.properties.EnumProperty<TurretPaint> PAINT =
			net.minecraft.world.level.block.state.properties.EnumProperty.create("paint", TurretPaint.class);
	public static final net.minecraft.world.level.block.state.properties.EnumProperty<TurretSupport> SUPPORT =
			net.minecraft.world.level.block.state.properties.EnumProperty.create("support", TurretSupport.class);
	public static final net.minecraft.world.level.block.state.properties.BooleanProperty SUPPORT_SIDE =
			net.minecraft.world.level.block.state.properties.BooleanProperty.create("support_side");
	public static final TagKey<Block> CREW_SPACE = BlockTags.create(new ResourceLocation("radaraddon", "turret_crew_space"));
	public static final TagKey<Block> SCOPE_REST = BlockTags.create(new ResourceLocation("radaraddon", "turret_scope_rest"));
	public static final net.minecraft.world.level.block.state.properties.BooleanProperty CARRIED =
			net.minecraft.world.level.block.state.properties.BooleanProperty.create("carried");

	/** Deprecated legacy elevation hub (kept registered for old-world safety; hidden from creative tabs). */
	public static final RegistryObject<Block> ELEVATION = BLOCKS.register("turret_elevation", TurretElevationBlock::new);
	public static final RegistryObject<Item> ELEVATION_ITEM = ITEMS.register("turret_elevation", () -> new BlockItem(ELEVATION.get(), new Item.Properties()));
	public static final RegistryObject<BlockEntityType<TurretElevationBlockEntity>> ELEVATION_BE = BES.register("turret_elevation",
			() -> BlockEntityType.Builder.of(TurretElevationBlockEntity::new, ELEVATION.get()).build(null));

	private TurretRegistry() {}

	public static void register(IEventBus bus) {
		BLOCKS.register(bus);
		ITEMS.register(bus);
		BES.register(bus);
		bus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() -> AllInteractionBehaviours
				.registerBehaviourProvider(state -> isLiveBlock(state) ? TurretLiveInteraction.INSTANCE : null)));
	}
}
