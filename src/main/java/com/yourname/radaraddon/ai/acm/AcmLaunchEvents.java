package com.yourname.radaraddon.ai.acm;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AcmLaunchEvents {
    static final AcmLaunchQueue QUEUE = new AcmLaunchQueue();
    private AcmLaunchEvents() {}

    /** After block-entity pilots, before NORMAL-priority BenchRunner tallies/cleans up this tick. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        QUEUE.flush(sl, sl.getGameTime());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) { QUEUE.unload(event.getLevel()); }
    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) { QUEUE.clear(); }
}
