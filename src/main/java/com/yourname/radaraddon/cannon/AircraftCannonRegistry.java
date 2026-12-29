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

    public static final RegistryObject<Block> HMG_127 = gun(AircraftCannonProfile.HMG_127);
    public static final RegistryObject<Block> GUN = gun(AircraftCannonProfile.SINGLE_20);
    public static final RegistryObject<Block> GUN30 = gun(AircraftCannonProfile.SINGLE_30);
    public static final RegistryObject<Block> GUN40 = gun(AircraftCannonProfile.SINGLE_40);
    public static final RegistryObject<Block> GUN57 = gun(AircraftCannonProfile.SINGLE_57);
    public static final RegistryObject<Block> GUN75 = gun(AircraftCannonProfile.SINGLE_75);
    public static final RegistryObject<Block> GUN_ROTARY = gun(AircraftCannonProfile.ROTARY_20);
    public static final RegistryObject<Block> GUN_HEAVY = gun(AircraftCannonProfile.HEAVY);
    public static final RegistryObject<Block> GUN_TWIN = gun(AircraftCannonProfile.TWIN);
    public static final RegistryObject<Item> HEI = ITEMS.register("ammo_hei", () -> new CannonSupplyItem(CannonAmmo.HEI));
    public static final RegistryObject<Item> API = ITEMS.register("ammo_api", () -> new CannonSupplyItem(CannonAmmo.API));
    public static final RegistryObject<Item> APHE = ITEMS.register("ammo_aphe", () -> new CannonSupplyItem(CannonAmmo.APHE));
    public static final RegistryObject<Item> APDS = ITEMS.register("ammo_apds", () -> new CannonSupplyItem(CannonAmmo.APDS));
    public static final RegistryObject<Item> VT = ITEMS.register("ammo_vt", () -> new CannonSupplyItem(CannonAmmo.VT));
    public static final RegistryObject<BlockEntityType<AircraftCannonBlockEntity>> GUN_BE = BES.register(GUN_ID,
            () -> BlockEntityType.Builder.of(AircraftCannonBlockEntity::new, GUN.get(), GUN30.get(), GUN_ROTARY.get(), GUN_HEAVY.get(), GUN_TWIN.get(), GUN40.get(), GUN57.get(), GUN75.get(), HMG_127.get()).build(null));
    public static final RegistryObject<EntityType<AutocannonShellEntity>> SHELL = shell(ROUND_ID);
    public static final RegistryObject<EntityType<AutocannonShellEntity>> SHELL30 = shell("shell_30mm_autocannon");
    public static final RegistryObject<EntityType<AutocannonShellEntity>> SHELL40 = shell("shell_40mm_autocannon");
    public static final RegistryObject<EntityType<AutocannonShellEntity>> SHELL57 = shell("shell_57mm_autocannon");
    public static final RegistryObject<EntityType<AutocannonShellEntity>> SHELL75 = shell("shell_75mm_autocannon");
    private static RegistryObject<EntityType<AutocannonShellEntity>> shell(String id) {
        return ENTITIES.register(id, () -> EntityType.Builder.<AutocannonShellEntity>of(AutocannonShellEntity::new, MobCategory.MISC)
                .sized(.12f, .12f).clientTrackingRange(8).updateInterval(4).noSave().noSummon()
                .build(NS + ":" + id));
    }

    public static final RegistryObject<SoundEvent> FIRE40 = sound("aircraft_cannon_40mm_fire", 128);
    public static final RegistryObject<SoundEvent> BOLT40 = sound("aircraft_cannon_40mm_bolt", 20);
    public static final RegistryObject<SoundEvent> FIRE57 = sound("aircraft_cannon_57mm_fire", 128);
    public static final RegistryObject<SoundEvent> BOLT57 = sound("aircraft_cannon_57mm_bolt", 20);
    public static final RegistryObject<SoundEvent> FIRE75 = sound("aircraft_cannon_75mm_fire", 128);
    public static final RegistryObject<SoundEvent> BOLT75 = sound("aircraft_cannon_75mm_bolt", 20);
    public static final RegistryObject<SoundEvent> ROTARY_LOOP = sound("aircraft_cannon_rotary_20mm_fire_loop", 128);
    public static final RegistryObject<SoundEvent> FIRE30 = sound("aircraft_cannon_30mm_fire", 128);
    public static final RegistryObject<SoundEvent> BOLT30 = sound("aircraft_cannon_30mm_bolt", 20);
    public static final RegistryObject<SoundEvent> HEAVY_LOOP = sound("heavy_rotary_cannon_30mm_fire_loop", 128);
    public static final RegistryObject<SoundEvent> TWIN_LOOP = sound("twin_autocannon_30mm_fire_loop", 128);
    public static final RegistryObject<SoundEvent> FIRE = sound(GUN_ID + "_fire", 100);
    public static final RegistryObject<SoundEvent> BOLT = sound(GUN_ID + "_bolt", 16);

    private static RegistryObject<SoundEvent> sound(String id, float range) {
        return SOUNDS.register(id, () -> SoundEvent.createFixedRangeEvent(new ResourceLocation(NS, id), range));
    }

    private static void registerMixes() {
        sound("cannon_mix.ignite", 40);
        for (String layer : new String[]{"near", "mid", "far"}) {
            sound("cannon_mix.internal." + layer, 640);
            sound("cannon_mix.airburst." + layer, 640);
        }
        for (String size : new String[]{"light", "medium", "heavy"})
            for (String zone : new String[]{"near", "mid", "far"})
                sound("cannon_mix.blast." + size + "." + zone, 640);
        for (var model : AircraftCannonProfile.values()) {
            int range = CannonSoundRules.range(model);
            for (int zone = 0; zone < 4; zone++) {
                if (model.rapid()) {
                    for (String phase : new String[]{"_start", "_loop", "_end"})
                        sound(CannonSoundRules.event(model, zone, phase), range);
                } else sound(CannonSoundRules.event(model, zone, ""), range);
            }
            if (model.spinUp > 0) {
                String root = "cannon_mix." + CannonSoundRules.bank(model);
                sound(root + ".spin", CannonSoundRules.MECHANICAL_RANGE);
                sound(root + ".coast", CannonSoundRules.MECHANICAL_RANGE);
            }
            if (!model.rapid()) sound("cannon_mix.load." + model.caliberMm, CannonSoundRules.MECHANICAL_RANGE);
        }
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
        registerMixes();
        SOUNDS.register(bus);
    }

    private AircraftCannonRegistry() {}
}
