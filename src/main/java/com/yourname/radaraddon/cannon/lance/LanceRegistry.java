package com.yourname.radaraddon.cannon.lance;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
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
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockEntity;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlockItem;

/**
 * LANCE-1 CBC 方镜筒光矛：只追加新 ID（4 方块/物品、1 BE、6+2 声音事件），不动已有注册。
 * 网络走独立通道 {@link LanceNetwork}（radaraddon:light_lance），不占主通道。
 */
public final class LanceRegistry {
    public static final String NS = "radaraddon";
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, NS);
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NS);
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, NS);
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, NS);

    private static BlockBehaviour.Properties props() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(5.0F, 6.0F)
                .sound(SoundType.NETHERITE_BLOCK).requiresCorrectToolForDrops().noOcclusion();
    }

    public static final RegistryObject<Block> RECEIVER = BLOCKS.register("light_lance_receiver",
            () -> new LanceModuleBlock(props(), LanceModuleKind.RECEIVER));
    public static final RegistryObject<Block> RADIATOR = BLOCKS.register("light_lance_radiator",
            () -> new LanceRadiatorBlock(props()));
    public static final RegistryObject<Block> GUIDE = BLOCKS.register("light_lance_guide",
            () -> new LanceModuleBlock(props(), LanceModuleKind.GUIDE));
    public static final RegistryObject<Block> MUZZLE = BLOCKS.register("light_lance_muzzle",
            () -> new LanceModuleBlock(props(), LanceModuleKind.MUZZLE));

    public static final RegistryObject<Item> RECEIVER_ITEM = ITEMS.register("light_lance_receiver",
            () -> new BigCannonBlockItem<>((LanceModuleBlock) RECEIVER.get(), new Item.Properties()));
    public static final RegistryObject<Item> RADIATOR_ITEM = ITEMS.register("light_lance_radiator",
            () -> new BigCannonBlockItem<>((LanceModuleBlock) RADIATOR.get(), new Item.Properties()));
    public static final RegistryObject<Item> GUIDE_ITEM = ITEMS.register("light_lance_guide",
            () -> new BigCannonBlockItem<>((LanceModuleBlock) GUIDE.get(), new Item.Properties()));
    public static final RegistryObject<Item> MUZZLE_ITEM = ITEMS.register("light_lance_muzzle",
            () -> new BigCannonBlockItem<>((LanceModuleBlock) MUZZLE.get(), new Item.Properties()));

    @SuppressWarnings("unchecked")
    public static final RegistryObject<BlockEntityType<BigCannonBlockEntity>> BE = BES.register("light_lance", () -> {
        BlockEntityType<BigCannonBlockEntity>[] box = new BlockEntityType[1];
        BlockEntityType<BigCannonBlockEntity> type = BlockEntityType.Builder.<BigCannonBlockEntity>of(
                (pos, state) -> new LanceBlockEntity(box[0], pos, state),
                RECEIVER.get(), RADIATOR.get(), GUIDE.get(), MUZZLE.get()).build(null);
        box[0] = type;
        return type;
    });

    // 声音：美术成品（Forts 来源，用户 11-06 同意仅本服内部用）转单声道；过载警报为合成。
    public static final RegistryObject<SoundEvent> SND_CHARGE = sound("light_lance_charge");
    public static final RegistryObject<SoundEvent> SND_FIRE_START = sound("light_lance_fire_start");
    public static final RegistryObject<SoundEvent> SND_FIRE_LOOP = sound("light_lance_fire_loop");
    public static final RegistryObject<SoundEvent> SND_STOP = sound("light_lance_stop");
    public static final RegistryObject<SoundEvent> SND_IMPACT = sound("light_lance_impact");
    public static final RegistryObject<SoundEvent> SND_OVERLOAD = sound("light_lance_overload");
    // LANCE-2：原始素材余下截段（只追加）
    public static final RegistryObject<SoundEvent> SND_READY = sound("light_lance_ready");
    public static final RegistryObject<SoundEvent> SND_VENT = sound("light_lance_vent");

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(NS, name)));
    }

    private LanceRegistry() {}

    public static void register(IEventBus bus) {
        LanceNetwork.init();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
        SOUNDS.register(bus);
        MinecraftForge.EVENT_BUS.register(LanceEnergyAttach.class);
        MinecraftForge.EVENT_BUS.register(LanceServer.class);
    }
    // 创造栏：RadarAddonCreativeTabs.appendLeftovers 自动收 radaraddon:* 新物品；这里再 accept 会重复崩溃，故不加。
}
