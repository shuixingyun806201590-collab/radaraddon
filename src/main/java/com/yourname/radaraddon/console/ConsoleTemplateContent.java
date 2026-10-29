package com.yourname.radaraddon.console;

import net.minecraft.core.registries.Registries;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;

/**
 * D6 注册（MOD 总线）：说明书 {@code console_manual}、布局记录 {@code console_layout_record}（新 ID，只创造模式、无配方）。
 * 自成一体，不改 {@link ConsoleContent}；创造栏由本模组标签页 leftovers 自动收录。
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConsoleTemplateContent {

    public static ConsoleManualItem MANUAL;
    public static ConsoleLayoutItem LAYOUT_RECORD;

    private ConsoleTemplateContent() {}

    @SubscribeEvent
    public static void register(RegisterEvent e) {
        e.register(Registries.ITEM, h -> {
            MANUAL = new ConsoleManualItem();
            LAYOUT_RECORD = new ConsoleLayoutItem();
            h.register(ConsoleContent.id("console_manual"), MANUAL);
            h.register(ConsoleContent.id("console_layout_record"), LAYOUT_RECORD);
        });
    }
}
