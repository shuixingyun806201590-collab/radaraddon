package com.yourname.radaraddon.cannon;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class AircraftCannonRegistry {
    private static final String NS = "radaraddon";
    private static final String GUN_ID = AircraftCannonProfile.SINGLE_20.id;
    public static final String ROUND_ID = "shell_20mm_autocannon";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, NS);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NS);
    private static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, NS);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, NS);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, NS);

    public static final RegistryObject<Block> GUN = gun(AircraftCannonProfile.SINGLE_20);
    public static final RegistryObject<Block> GUN30 = gun(AircraftCannonProfile.SINGLE_30);
    public static final RegistryObject<Block> GUN_ROTARY = gun(AircraftCannonProfile.ROTARY_20);
    public static final RegistryObject<Item> HEI = ITEMS.register("ammo_hei", () -> new CannonSupplyItem(CannonAmmo.HEI));
    public static final RegistryObject<Item> API = ITEMS.register("ammo_api", () -> new CannonSupplyItem(CannonAmmo.API));
    public static final RegistryObject<Item> APDS = ITEMS.register("ammo_apds", () -> new CannonSupplyItem(CannonAmmo.APDS));
    public static final RegistryObject<BlockEntityType<AircraftCannonBlockEntity>> GUN_BE = BES.register(GUN_ID,
            () -> BlockEntityType.Builder.of(AircraftCannonBlockEntity::new, GUN.get(), GUN30.get(), GUN_ROTARY.get()).build(null));
    public static final RegistryObject<EntityType<AircraftCannonShell>> SHELL = ENTITIES.register(ROUND_ID, () ->
            EntityType.Builder.<AircraftCannonShell>of(AircraftCannonShell::new, MobCategory.MISC)
                    .sized(.12f, .12f).clientTrackingRange(8).updateInterval(2).noSave().noSummon()
                    .build(NS + ":" + ROUND_ID));
    public static final RegistryObject<SoundEvent> FIRE = sound(GUN_ID + "_fire", 100);
    public static final RegistryObject<SoundEvent> BOLT = sound(GUN_ID + "_bolt", 16);

    private static RegistryObject<SoundEvent> sound(String id, float range) {
        return SOUNDS.register(id, () -> SoundEvent.createFixedRangeEvent(new ResourceLocation(NS, id), range));
    }

    private static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4, 7).sound(SoundType.METAL).noOcclusion();
    }

    private static RegistryObject<Block> gun(AircraftCannonProfile profile) {
        RegistryObject<Block> block = BLOCKS.register(profile.id, () -> new AircraftCannonBlock(metal().dynamicShape(), profile));
        ITEMS.register(profile.id, () -> new BlockItem(block.get(), new Item.Properties().stacksTo(16)));
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
        ENTITIES.register(bus);
        SOUNDS.register(bus);
    }

    private AircraftCannonRegistry() {}
}
