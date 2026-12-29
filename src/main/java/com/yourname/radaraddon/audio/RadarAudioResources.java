package com.yourname.radaraddon.audio;

import java.io.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public record RadarAudioResources(ResourceManager manager) implements RadarSoundCatalog.Resources {
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((ResourceManagerReloadListener) resources ->
                RadarAudioClient.reload(new RadarAudioResources(resources)));
    }
    @Override public InputStream open(String ns, String path) throws IOException {
        return manager.open(new ResourceLocation(ns, path));
    }
    @Override public List<RadarSoundCatalog.Manifest> manifests(String ns) {
        List<RadarSoundCatalog.Manifest> sources = new ArrayList<>();
        for (var r : manager.getResourceStack(new ResourceLocation(ns, "sounds.json"))) sources.add(r::open);
        return sources;
    }
}
