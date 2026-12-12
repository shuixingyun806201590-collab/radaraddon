package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.debug.CombatPerfProbe;
import com.yourname.radaraddon.world.FlightFramePressure;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class FlightFrameMonitor {
    private static Object world;

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused() || mc.screen != null || !mc.isWindowActive()) {
            FlightFramePressure.reset();
            world = null;
            return;
        }
        if (world != mc.level.dimension()) {
            world = mc.level.dimension();
            FlightFramePressure.reset();
        }
        FlightFramePressure.frame(mc.player.getUUID(), System.nanoTime());
        CombatPerfProbe.max(CombatPerfProbe.PRESSURE, FlightFramePressure.local());
    }
}
