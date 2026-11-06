package com.yourname.radaraddon.beampd.client;

import com.yourname.radaraddon.beampd.BeamPdRegistry;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** LZ-1 client registration: turret renderer, panel screen, beam tracker hook. */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BeamPdClient {
    private BeamPdClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerBlockEntityRenderer(BeamPdRegistry.BE.get(), BeamPdRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        BeamPdBeams.install();
        e.enqueueWork(() -> MenuScreens.register(BeamPdRegistry.MENU.get(), BeamPdScreen::new));
    }
}
