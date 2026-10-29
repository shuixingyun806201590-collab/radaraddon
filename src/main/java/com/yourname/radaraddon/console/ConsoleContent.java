package com.yourname.radaraddon.console;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.RegisterEvent;

/**
 * 操作台注册（TK-007 1.1，全部新 ID {@code radaraddon:console_*}）。照 {@code ArrayContent} 自成一体，
 * 不动 RadarAddonMod 的 DeferredRegister。创造栏：本模组标签页的 leftovers 自动收录。
 * 席位椅 {@code console_seat} 归 D5，部件/线缆物品归 D2a/D2b。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConsoleContent {

    public static ConsolePanelBlock PANEL_WALL;
    public static ConsolePanelBlock PANEL_DESK;
    public static ConsolePanelBlock PANEL_SLANT;
    public static ConsoleFrameBlock FRAME;
    public static ConsoleCoreBlock CORE;
    public static BlockEntityType<ConsolePanelBlockEntity> PANEL_ENTITY;
    public static BlockEntityType<ConsoleCoreBlockEntity> CORE_ENTITY;
    public static MenuType<ConsoleCoreMenu> CORE_MENU;

    private ConsoleContent() {}

    public static ResourceLocation id(String s) {
        return new ResourceLocation("radaraddon", s);
    }

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK, h -> {
            PANEL_WALL = new ConsolePanelBlock(ConsolePanelShape.WALL);
            PANEL_DESK = new ConsoleDeskPanelBlock();
            PANEL_SLANT = new ConsolePanelBlock(ConsolePanelShape.SLANT);
            FRAME = new ConsoleFrameBlock();
            CORE = new ConsoleCoreBlock();
            h.register(id("console_panel_wall"), PANEL_WALL);
            h.register(id("console_panel_desk"), PANEL_DESK);
            h.register(id("console_panel_slant"), PANEL_SLANT);
            h.register(id("console_frame"), FRAME);
            h.register(id("console_core"), CORE);
        });
        e.register(Registries.ITEM, h -> {
            h.register(id("console_panel_wall"), blockItem(PANEL_WALL));
            h.register(id("console_panel_desk"), blockItem(PANEL_DESK));
            h.register(id("console_panel_slant"), blockItem(PANEL_SLANT));
            h.register(id("console_frame"), blockItem(FRAME));
            h.register(id("console_core"), blockItem(CORE));
        });
        e.register(Registries.BLOCK_ENTITY_TYPE, h -> {
            PANEL_ENTITY = BlockEntityType.Builder.of(ConsolePanelBlockEntity::new, PANEL_WALL, PANEL_DESK, PANEL_SLANT)
                    .build(null);
            CORE_ENTITY = BlockEntityType.Builder.of(ConsoleCoreBlockEntity::new, CORE).build(null);
            h.register(id("console_panel"), PANEL_ENTITY);
            h.register(id("console_core"), CORE_ENTITY);
        });
        e.register(Registries.MENU, h -> {
            CORE_MENU = IForgeMenuType.create(ConsoleCoreMenu::read);
            h.register(id("console_core"), CORE_MENU);
        });
    }

    private static BlockItem blockItem(Block b) {
        return new BlockItem(b, new Item.Properties());
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent e) {
        e.enqueueWork(ConsoleNetwork::register);
    }
}
