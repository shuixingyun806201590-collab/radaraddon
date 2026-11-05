package com.yourname.radaraddon.antimissile.client;

import com.yourname.radaraddon.antimissile.AmRegistry;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AmClient {
    private AmClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(AmRegistry.SEA_SPARROW.get(), SeaSparrowRenderer::new);
        e.registerBlockEntityRenderer(AmRegistry.SEARAM_BE.get(), SeaRamRenderer::new);
    }

    /** RAM-1: SeaRAM panel. */
    @SubscribeEvent
    public static void screens(FMLClientSetupEvent e) {
        e.enqueueWork(() -> MenuScreens.register(AmRegistry.SEARAM_MENU.get(), SeaRamScreen::new));
    }
}
