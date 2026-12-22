package com.yourname.radaraddon.debug;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.testflight.craft.FlightLuaTask;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Samples only a continuously active server tick. No world references or game API calls on the worker. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class ServerTickStallProbe {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableTickStallProbe");
    private static volatile Thread worker;
    private static volatile long started;
    private static volatile long serverId;
    private ServerTickStallProbe() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(TickEvent.ServerTickEvent event) {
        if (OFF || event.phase != TickEvent.Phase.START || !event.getServer().isSameThread()) return;
        if (worker == null) {
            serverId = Thread.currentThread().getId();
            Thread sampler = new Thread(ServerTickStallProbe::watch, "radaraddon-tick-stalls");
            sampler.setDaemon(true);
            worker = sampler;
            sampler.start();
        }
        started = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent event) {
        if (!OFF && event.phase == TickEvent.Phase.END && Thread.currentThread().getId() == serverId) started = 0;
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        started = 0;
        Thread previous = worker;
        worker = null;
        if (previous != null) previous.interrupt();
    }

    private static void watch() {
        long lastTick = 0, lastSample = 0;
        int count = 0;
        try {
            while (worker == Thread.currentThread()) {
                Thread.sleep(100);
                long tick = started;
                if (tick == 0) continue;
                long now = System.nanoTime();
                if (now - tick < 250_000_000L || (lastSample != 0 && now - lastSample < 1_000_000_000L)) continue;
                if (tick != lastTick) { lastTick = tick; count = 0; }
                if (count >= 6) continue;
                lastSample = now;
                ThreadMXBean bean = ManagementFactory.getThreadMXBean();
                ThreadInfo server = bean.getThreadInfo(serverId, 36);
                if (server == null || started != tick || worker != Thread.currentThread()) continue;
                StringBuilder report = new StringBuilder(2048);
                report.append(FlightLuaTask.status());
                append(report, server);
                long lua = FlightLuaTask.activeWorker();
                if (lua > 0) {
                    ThreadInfo script = bean.getThreadInfo(lua, 20);
                    if (script != null && lua == FlightLuaTask.activeWorker()) append(report, script);
                }
                for (ThreadInfo t : bean.getThreadInfo(bean.getAllThreadIds(), 0)) {
                    if (t == null || !t.getThreadName().startsWith("Physics thread")) continue;
                    ThreadInfo physics = bean.getThreadInfo(t.getThreadId(), 16);
                    if (physics != null) append(report, physics);
                    break;
                }
                if (worker != Thread.currentThread()) return;
                RadarAddonMod.LOGGER.warn("[TickStall] elapsedMs={} sample={}{}", (now-tick)/1_000_000L, ++count, report);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            RadarAddonMod.LOGGER.warn("[TickStall] sampling unavailable for this session", failure);
        }
    }

    private static void append(StringBuilder out, ThreadInfo info) {
        out.append('\n').append(info.getThreadName()).append(' ').append(info.getThreadState());
        if (info.getLockName()!=null) out.append(" lock=").append(info.getLockName()).append(" owner=").append(info.getLockOwnerName());
        for (StackTraceElement frame : info.getStackTrace()) out.append("\n  at ").append(frame);
    }
}
