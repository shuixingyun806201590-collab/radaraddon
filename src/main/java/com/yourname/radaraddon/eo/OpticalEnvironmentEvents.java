package com.yourname.radaraddon.eo;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon")
public final class OpticalEnvironmentEvents {
    private OpticalEnvironmentEvents() {}
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level)) return;
        OpticalTerrainCache.tick(level); OpticalObscurants.tick(level);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel level) {
            OpticalTerrainCache.clear(level); OpticalObscurants.clear(level); OpticalVisibilityService.clear(level);
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent e) {
        OpticalTerrainCache.clearAll(); OpticalObscurants.clearAll(); OpticalVisibilityService.clearAll();
    }
    @SubscribeEvent public static void chunk(ChunkEvent.Load e) {
        if (e.getLevel() instanceof ServerLevel level) OpticalTerrainCache.invalidate(level, e.getChunk().getPos().x, e.getChunk().getPos().z);
    }
    @SubscribeEvent public static void block(BlockEvent e) {
        if (e.getLevel() instanceof ServerLevel level) OpticalTerrainCache.invalidate(level, e.getPos().getX() >> 4, e.getPos().getZ() >> 4);
    }
}
