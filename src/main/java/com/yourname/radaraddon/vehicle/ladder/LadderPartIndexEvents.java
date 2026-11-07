package com.yourname.radaraddon.vehicle.ladder;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * BL-4: LadderPartIndex forgets a Level's ladders when it goes away. LevelEvent.Unload covers a dimension unloading on the
 * server (and every level at server stop) and the client leaving a world (changing dimension, disconnecting:
 * Minecraft.setLevel / clearLevel post it). Server stop clears whatever is left. The store lives on the Level itself, so
 * nothing static can keep an old Level. Top-level (EventBus).
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class LadderPartIndexEvents {
    private LadderPartIndexEvents() {}

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof Level level) LadderPartIndex.clear(level);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) {
        for (ServerLevel level : e.getServer().getAllLevels()) LadderPartIndex.clear(level);
    }
}
