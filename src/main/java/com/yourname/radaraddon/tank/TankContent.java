package com.yourname.radaraddon.tank;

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
import java.util.function.Supplier;

public final class TankContent {
    private static final String MOD = "radaraddon";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MOD);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MOD);
    private static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, MOD);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MOD);

    public static final RegistryObject<TankCannonBlock> GUN105 = block("tank_cannon_105mm", () -> new TankCannonBlock(105));
    public static final RegistryObject<TankCannonBlock> GUN120 = block("tank_cannon_120mm", () -> new TankCannonBlock(120));
    public static final RegistryObject<TankCannonBlock> GUN125 = block("tank_cannon_125mm", () -> new TankCannonBlock(125));
    public static final RegistryObject<TankCommandSeatBlock> SEAT = block("tank_command_seat", TankCommandSeatBlock::new);
    public static final RegistryObject<TankPanoramicSightBlock> PANORAMA = block("tank_panoramic_sight", TankPanoramicSightBlock::new);
    public static final RegistryObject<Item> APFSDS = ammo("apfsds"), HEATFS = ammo("heatfs"),
            HEFRAG = ammo("hefrag"), ATGM = ammo("atgm");
    public static final RegistryObject<BlockEntityType<TankCannonBlockEntity>> GUN_BE = BES.register("tank_cannon",
            () -> BlockEntityType.Builder.of(TankCannonBlockEntity::new,GUN105.get(),GUN120.get(),GUN125.get()).build(null));
    public static final RegistryObject<BlockEntityType<TankSeatBlockEntity>> SEAT_BE = BES.register("tank_command_seat",
            () -> BlockEntityType.Builder.of(TankSeatBlockEntity::new,SEAT.get()).build(null));
    public static final RegistryObject<BlockEntityType<TankPanoramicSightBlockEntity>> PANORAMA_BE = BES.register("tank_panoramic_sight",
            () -> BlockEntityType.Builder.of(TankPanoramicSightBlockEntity::new,PANORAMA.get()).build(null));
    public static final RegistryObject<EntityType<TankSeatEntity>> SEAT_ENTITY = ENTITIES.register("tank_seat",
            () -> EntityType.Builder.<TankSeatEntity>of(TankSeatEntity::new,MobCategory.MISC)
                    .sized(.45f,.4f).noSave().noSummon().clientTrackingRange(8).build("radaraddon:tank_seat"));

    private static <T extends Block> RegistryObject<T> block(String id, Supplier<T> supplier) {
        RegistryObject<T> b = BLOCKS.register(id, supplier);
        ITEMS.register(id, () -> new BlockItem(b.get(), new Item.Properties()));
        return b;
    }
    private static RegistryObject<Item> ammo(String name) {
        return ITEMS.register("tank_ammo_"+name, () -> new Item(new Item.Properties().stacksTo(1)));
    }
    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
        ENTITIES.register(bus);
        TankNetwork.register();
    }
    private TankContent() {}
}
