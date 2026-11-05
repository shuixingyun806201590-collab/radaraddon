package com.yourname.radaraddon.beampd;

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

/** LZ-1 entries (all new, appended): block / item / block entity / menu {@code radaraddon:beam_pd}. No sound added (reuses). */
public final class BeamPdRegistry {
    private BeamPdRegistry() {}

    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "radaraddon");
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "radaraddon");
    public static final DeferredRegister<BlockEntityType<?>> BES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, "radaraddon");
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, "radaraddon");

    public static final RegistryObject<Block> BLOCK = BLOCKS.register("beam_pd", () -> new BeamPdBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY).strength(4.0F, 8.0F).sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final RegistryObject<Item> ITEM = ITEMS.register("beam_pd", () -> new BeamPdItem(BLOCK.get(), new Item.Properties()));
    public static final RegistryObject<BlockEntityType<BeamPdBlockEntity>> BE = BES.register("beam_pd",
            () -> BlockEntityType.Builder.of(BeamPdBlockEntity::new, BLOCK.get()).build(null));
    public static final RegistryObject<MenuType<BeamPdMenu>> MENU = MENUS.register("beam_pd",
            () -> IForgeMenuType.create((windowId, inv, data) -> new BeamPdMenu(windowId, inv, data.readBlockPos())));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BES.register(bus);
        MENUS.register(bus);
    }
}
