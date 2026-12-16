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
    private static java.lang.ref.WeakReference<Object> active = new java.lang.ref.WeakReference<>(null);

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        FlightTraceContext.pause(mc.isPaused());
        boolean changed = active.get() != mc.level;
        if (changed) active = new java.lang.ref.WeakReference<>(mc.level);
        RenderPacing.frame(System.nanoTime(), changed || mc.level == null || mc.player == null
                || mc.isPaused() || !mc.isWindowActive());
        boolean inactive = mc.level == null || mc.player == null || mc.isPaused() || mc.screen != null || !mc.isWindowActive();
        Runtime vm = Runtime.getRuntime();
        com.yourname.radaraddon.world.TerrainPacing.frame(System.nanoTime(), changed || inactive,
                !inactive && mc.hasSingleplayerServer() ? mc.player.getUUID() : null,
                vm.totalMemory() - vm.freeMemory() >= vm.maxMemory() * 9 / 10);
        if (inactive) {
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
