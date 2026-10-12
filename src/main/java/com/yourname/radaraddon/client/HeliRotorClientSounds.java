package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Ensures one looping sound set per spinning rotor (WariumVS assets).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HeliRotorClientSounds {

    private static final Map<Long, EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound>> ACTIVE = new HashMap<>();

    private HeliRotorClientSounds() {}

    /** Called from client BE tick when throttle/rpm active. */
    public static void ensurePlaying(HeliRotorBlockEntity be) {
        if (be == null || be.getLevel() == null || !be.getLevel().isClientSide) return;
        if (be.getThrottle() > 0.02f || be.spinRatio() > 0.03f) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getSoundManager() == null) return;

            long key = be.getBlockPos().asLong();
            EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound> layers =
                    ACTIVE.computeIfAbsent(key, k -> new EnumMap<>(HeliRotorLoopSound.Layer.class));

            for (HeliRotorLoopSound.Layer layer : HeliRotorLoopSound.Layer.values()) {
                HeliRotorLoopSound existing = layers.get(layer);
                if (existing != null && !existing.isStopped()) continue;
                HeliRotorLoopSound s = new HeliRotorLoopSound(be, layer);
                layers.put(layer, s);
                mc.getSoundManager().play(s);
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ACTIVE.isEmpty()) return;
        Iterator<Map.Entry<Long, EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound>>> it =
                ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound>> e = it.next();
            boolean any = false;
            for (HeliRotorLoopSound s : e.getValue().values()) {
                if (s != null && !s.isStopped()) {
                    any = true;
                    break;
                }
            }
            if (!any) it.remove();
        }
    }

    public static void stopAt(BlockPos pos) {
        EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound> layers = ACTIVE.remove(pos.asLong());
        if (layers == null) return;
        for (HeliRotorLoopSound s : layers.values()) {
            if (s != null) s.requestStop();
        }
    }
}
