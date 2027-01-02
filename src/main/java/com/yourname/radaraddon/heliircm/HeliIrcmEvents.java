package com.yourname.radaraddon.heliircm;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Loaded-section changes invalidate even same-tick empty results; no blocks are loaded here. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class HeliIrcmEvents {
    private HeliIrcmEvents() {}
    @SubscribeEvent public static void load(ChunkEvent.Load event) { chunk(event); }
    @SubscribeEvent public static void unloadChunk(ChunkEvent.Unload event) { chunk(event); }
    private static void chunk(ChunkEvent event) {
        if (event.getLevel() instanceof ServerLevel level && VsPhysics.isLiveLevel(level)) HeliIrcmService.clearAll();
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level
                && VsPhysics.isLiveLevel(level)) HeliIrcmAutoDispense.expire(level);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent event) {
        // Logical representations can detach without ending flight. Their runtime releases on cleanup.
        if (event.getLevel() instanceof ServerLevel level && HeliIrcmAutoDispense.tracked(level, event.getEntity().getUUID())
                && !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(event.getEntity())) {
            HeliIrcmAutoDispense.release(level, event.getEntity().getUUID());
        }
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            HeliIrcmService.clearAll();
            HeliIrcmAutoDispense.clear(level);
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        HeliIrcmService.clearAll();
        HeliIrcmAutoDispense.clearAll();
    }
}
