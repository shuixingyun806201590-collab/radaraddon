package com.yourname.radaraddon.antimissile;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** ART-INT-1 anti-missile entries (all new): Sea Sparrow interceptor entity, SeaRAM turret block / item / block entity; RAM-1 menu. */
public final class AmRegistry {
    private AmRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, "radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
    /** RAM-1 (new, appended): SeaRAM panel menu. */
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, "radaraddon");

    /** Same tracking as the bread portable anti-missile interceptor (range 128, interval 1, 0.25 box). */
    public static final RegistryObject<EntityType<SeaSparrowPortableantimissileEntity>> SEA_SPARROW = ENTITY_TYPES.register("rim7_portableantimissilemissile",
            () -> EntityType.Builder.<SeaSparrowPortableantimissileEntity>of(SeaSparrowPortableantimissileEntity::new, MobCategory.MISC)
                    .setShouldReceiveVelocityUpdates(true).setTrackingRange(128).setUpdateInterval(1).sized(0.25f, 0.25f)
                    .build("rim7_portableantimissilemissile"));

    /** Strength / sound as the bread CIWS it is converted from (RadarAddonMod CIWS_BLOCK). */
    public static final RegistryObject<Block> SEARAM = BLOCKS.register("searam", () -> new SeaRamBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY).strength(4.0F, 8.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> SEARAM_ITEM = ITEMS.register("searam", () -> new SeaRamItem(SEARAM.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<SeaRamBlockEntity>> SEARAM_BE = BES.register("searam",
            () -> BlockEntityType.Builder.of(SeaRamBlockEntity::new, SEARAM.get()).build(null));

    /** RAM-1: menu id {@code radaraddon:searam} (a menu registry entry, distinct from the block / BE ids of the same name). */
    public static final RegistryObject<MenuType<SeaRamMenu>> SEARAM_MENU = MENUS.register("searam",
            () -> IForgeMenuType.create((windowId, inv, data) -> new SeaRamMenu(windowId, inv, data.readBlockPos())));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITY_TYPES.register(bus);
        BES.register(bus);
        MENUS.register(bus);
    }
}
