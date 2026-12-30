package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Ensures one looping sound set per spinning rotor.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HeliRotorClientSounds {

    private static final Map<Long, EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound>> ACTIVE = new HashMap<>();
    private static final RotorSoundMix MIX = new RotorSoundMix();

    private HeliRotorClientSounds() {}

    /** Called from client BE tick when throttle/rpm active. */
    public static void ensurePlaying(HeliRotorBlockEntity be) {
        if (be == null || be.getLevel() == null || !be.getLevel().isClientSide) return;
        if (be.spinRatio() > 0.001f) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getSoundManager() == null) return;

            long key = be.getBlockPos().asLong();
            EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound> layers =
                    ACTIVE.computeIfAbsent(key, k -> new EnumMap<>(HeliRotorLoopSound.Layer.class));

            for (var layer : HeliRotorLoopSound.LAYERS) {
                HeliRotorLoopSound existing = layers.get(layer);
                if (existing != null && !existing.isStopped()) {
                    if (existing.be == be) continue;
                    existing.requestStop();
                }
                HeliRotorLoopSound s = new HeliRotorLoopSound(be, layer);
                layers.put(layer, s);
                mc.getSoundManager().play(s);
            }
        }
    }

    static float gain(long ship) { return MIX.gain(ship); }

    // Count blocks once, before the independent mixer ticks the three sound instances.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        var seat = VsPhysics.clientCarrier(mc.player);
        MIX.reset(seat == null ? 0 : seat.getId(), HitSfxClientConfig.rotorVolume());
        Iterator<Map.Entry<Long, EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound>>> it =
                ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            var layers = it.next().getValue();
            boolean active = false;
            long id = 0;
            for (var layer : HeliRotorLoopSound.LAYERS) {
                var sound = layers.get(layer);
                if (sound == null || sound.isStopped()) continue;
                if (!active) {
                    var be = sound.be;
                    if (mc.level == null || be.isRemoved() || be.getLevel() != mc.level || !(be.spinRatio() > .001f)) {
                        for (var stale : layers.values()) stale.requestStop();
                        break;
                    }
                    var ship = VsPhysics.clientShipAt(mc.level, be.getBlockPos());
                    id = ship == null ? 0 : ship.getId();
                    MIX.addRotor(id);
                    active = true;
                }
                sound.sourceShip = id;
            }
            if (!active) it.remove();
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        for (var layers : ACTIVE.values()) for (var sound : layers.values()) sound.requestStop();
        ACTIVE.clear();
        MIX.reset(0, 1);
    }

    public static void stopAt(BlockPos pos) {
        EnumMap<HeliRotorLoopSound.Layer, HeliRotorLoopSound> layers = ACTIVE.remove(pos.asLong());
        if (layers == null) return;
        for (HeliRotorLoopSound s : layers.values()) {
            if (s != null) s.requestStop();
        }
    }
}
