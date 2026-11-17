package com.yourname.radaraddon.cannon.giant;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * ROT-2b giant rotary cannon: new ids only (7 blocks + items, the barrel placeholder block, 4 block entity types). No
 * network channel: the master syncs through block-entity update packets and block events.
 */
public final class GiantRegistry {
    public static final String NS = "radaraddon";
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, NS);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NS);
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, NS);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, NS);
    /**
     * Rotor loop (volume / pitch follow rpm) with a start / stop, the firing loop with a start / end (War Thunder's GAU-8, user
     * 11-17; CBC's report still marks every actual round), a shell dropping into a column, the pin falling on an empty column.
     */
    public static final RegistryObject<SoundEvent> SND_SPIN = sound("rotary_giant_spin"), SND_SPIN_START = sound("rotary_giant_spin_start"),
            SND_SPIN_STOP = sound("rotary_giant_spin_stop"), SND_FIRE_START = sound("rotary_giant_fire_start"),
            SND_FIRE_LOOP = sound("rotary_giant_fire_loop"), SND_FIRE_END = sound("rotary_giant_fire_end"),
            SND_FEED = sound("rotary_giant_feed"), SND_DRY = sound("rotary_giant_dry");

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5.0F, 8.0F).sound(SoundType.NETHERITE_BLOCK)
                .requiresCorrectToolForDrops().noOcclusion();
    }

    public static final RegistryObject<Block> CASING = BLOCKS.register("rotary_giant_casing", () -> new GiantCasingBlock(metal()));
    public static final RegistryObject<Block> DRIVE = BLOCKS.register("rotary_giant_drive", () -> new GiantDriveBlock(metal()));
    public static final RegistryObject<Block> SPINE = BLOCKS.register("rotary_giant_spine", () -> new GiantSpineBlock(metal(), false));
    public static final RegistryObject<Block> CLAMP_SPINE = BLOCKS.register("rotary_giant_clamp_spine", () -> new GiantSpineBlock(metal(), true));
    public static final RegistryObject<Block> FEEDER = BLOCKS.register("rotary_giant_feeder", () -> new GiantFeederBlock(metal()));
    public static final RegistryObject<Block> ADAPTER = BLOCKS.register("rotary_giant_mount_adapter", () -> new GiantAdapterBlock(metal()));
    public static final RegistryObject<Block> AMMO_BOX = BLOCKS.register("rotary_ammo_box", () -> new GiantAmmoBoxBlock(
            BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GREEN).strength(2.5F, 6.0F).sound(SoundType.METAL).noOcclusion()));
    public static final RegistryObject<Block> BARREL_SLOT = BLOCKS.register("rotary_giant_barrel_slot", () -> new GiantBarrelSlotBlock(
            metal().noLootTable()));

    static {
        for (RegistryObject<Block> b : java.util.List.of(CASING, DRIVE, SPINE, CLAMP_SPINE, FEEDER, ADAPTER, AMMO_BOX))
            ITEMS.register(b.getId().getPath(), () -> new BlockItem(b.get(), new Item.Properties()));
    }

    public static final RegistryObject<BlockEntityType<GiantCasingBlockEntity>> CASING_BE = BES.register("rotary_giant_casing",
            () -> BlockEntityType.Builder.of(GiantCasingBlockEntity::new, CASING.get()).build(null));
    @SuppressWarnings("unchecked")
    public static final RegistryObject<BlockEntityType<GiantDriveBlockEntity>> DRIVE_BE = BES.register("rotary_giant_drive", () -> {
        BlockEntityType<GiantDriveBlockEntity>[] box = new BlockEntityType[1];
        box[0] = BlockEntityType.Builder.<GiantDriveBlockEntity>of((pos, st) -> new GiantDriveBlockEntity(box[0], pos, st), DRIVE.get()).build(null);
        return box[0];
    });
    public static final RegistryObject<BlockEntityType<GiantBarrelSlotBlockEntity>> SLOT_BE = BES.register("rotary_giant_barrel_slot",
            () -> BlockEntityType.Builder.of(GiantBarrelSlotBlockEntity::new, BARREL_SLOT.get()).build(null));
    public static final RegistryObject<BlockEntityType<GiantAmmoBoxBlockEntity>> AMMO_BE = BES.register("rotary_ammo_box",
            () -> BlockEntityType.Builder.of(GiantAmmoBoxBlockEntity::new, AMMO_BOX.get()).build(null));

    private GiantRegistry() {}

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(NS, name)));
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
        SOUNDS.register(bus);
        MinecraftForge.EVENT_BUS.register(GiantEvents.class);
        GiantContraptionTypes.prepare();   // P2: radaraddon:mounted_giant_rotary_cannon (CBC mount), before any world loads
    }
    // 创造栏：RadarAddonCreativeTabs.appendLeftovers 自动收 radaraddon:* 新物品。
}
