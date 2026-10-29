package com.yourname.radaraddon.console;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/**
 * <b>D1 桩</b>：注册三种面板方块、方块物品与面板 BE 类型（Registry ID 按 TK-007 §1.1：
 * {@code radaraddon:console_panel_wall/desk/slant}，BE {@code radaraddon:console_panel}）。
 * D1 合入后<b>删除本类</b>，由 D1 的注册代码接管；ID 不变所以存档/配方无影响。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConsoleD1Stub {

    public static final String BE_ID = "console_panel";

    public static ConsolePanelBlock PANEL_WALL;
    public static ConsolePanelBlock PANEL_DESK;
    public static ConsolePanelBlock PANEL_SLANT;
    public static ConsolePanelBlock[] PANELS;
    public static Item[] PANEL_ITEMS;
    public static BlockEntityType<ConsolePanelBlockEntity> PANEL_ENTITY;

    private ConsoleD1Stub() {}

    public static ResourceLocation id(String s) {
        return new ResourceLocation("radaraddon", s);
    }

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.BLOCK, h -> {
            PANEL_WALL = new ConsolePanelBlock(ConsolePanelKind.WALL);
            PANEL_DESK = new ConsolePanelBlock(ConsolePanelKind.DESK);
            PANEL_SLANT = new ConsolePanelBlock(ConsolePanelKind.SLANT);
            PANELS = new ConsolePanelBlock[]{PANEL_WALL, PANEL_DESK, PANEL_SLANT};
            for (ConsolePanelBlock b : PANELS) h.register(id(b.kind.id), b);
        });
        e.register(Registries.ITEM, h -> {
            PANEL_ITEMS = new Item[PANELS.length];
            for (int i = 0; i < PANELS.length; i++) {
                PANEL_ITEMS[i] = new BlockItem(PANELS[i], new Item.Properties());
                h.register(id(PANELS[i].kind.id), PANEL_ITEMS[i]);
            }
        });
        e.register(Registries.BLOCK_ENTITY_TYPE, h -> {
            PANEL_ENTITY = BlockEntityType.Builder.of(ConsolePanelBlockEntity::new, PANELS).build(null);
            h.register(id(BE_ID), PANEL_ENTITY);
        });
    }
}
