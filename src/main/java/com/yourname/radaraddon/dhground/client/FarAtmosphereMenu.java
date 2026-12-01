package com.yourname.radaraddon.dhground.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class FarAtmosphereMenu {
    private static boolean requested;
    private FarAtmosphereMenu() {}
    @SubscribeEvent public static void init(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen screen)) return;
        event.addListener(Button.builder(Component.literal("远景与天气"), b ->
                Minecraft.getInstance().setScreen(new FarAtmosphereScreen(screen)))
                .bounds(8, screen.height - 26, 108, 20).build());
    }
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_atmosphere").executes(c -> {
            requested = true;
            return 1;
        }));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !requested) return;
        requested = false;
        Minecraft.getInstance().setScreen(new FarAtmosphereScreen(null));
    }
}
