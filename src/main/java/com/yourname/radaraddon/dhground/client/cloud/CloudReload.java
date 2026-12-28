package com.yourname.radaraddon.dhground.client.cloud;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class CloudReload {
    private CloudReload() {}
    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            CumulusRenderer.reload();
            FalloutFilm.reload();
            com.mojang.blaze3d.systems.RenderSystem.recordRenderCall(PackAtmosphere::release);
        });
    }
}
