package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleContent;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ConsoleClientSetup {

    private ConsoleClientSetup() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> MenuScreens.register(ConsoleContent.CORE_MENU, ConsoleCoreScreen::new));
        // PL-008 D3b：CRT 视频 / 显示参数按线缆解析（替换 D4 的桩）
        ConsoleVideoSource.setResolver(ConsoleWireResolver.INSTANCE);
    }
}
