package com.yourname.radaraddon.debug;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.testflight.craft.FlightLuaTask;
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
    private static volatile Thread server;
    // Full paired captures are opt-in. Normal diagnosis must never enumerate JVM
    // threads or issue a series of MXBean thread dumps on a wedged tick.
    private static final boolean PAIRED = Boolean.getBoolean("radaraddon.pairedStallStacks");
    private ServerTickStallProbe() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(TickEvent.ServerTickEvent event) {
        if (OFF || event.phase != TickEvent.Phase.START || !event.getServer().isSameThread()) return;
        if (worker == null) {
            server = Thread.currentThread();
            Thread sampler = new Thread(ServerTickStallProbe::watch, "radaraddon-tick-stalls");
            sampler.setDaemon(true);
            worker = sampler;
            sampler.start();
        }
        started = System.nanoTime();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void end(TickEvent.ServerTickEvent event) {
        if (!OFF && event.phase == TickEvent.Phase.END && Thread.currentThread() == server) started = 0;
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event) {
        started = 0;
        Thread previous = worker;
        worker = null;
        server = null;
        if (previous != null) previous.interrupt();
    }

    static long cooldown(long cost) {
        return cost >= 25_000_000L ? 30_000_000_000L : cost >= 5_000_000L ? 10_000_000_000L : 2_000_000_000L;
    }

    private static void watch() {
        long lastTick = 0, retry = 0;
        try {
            while (worker == Thread.currentThread()) {
                Thread.sleep(100);
                long tick = started;
                long now = System.nanoTime();
                if (tick == 0 || tick == lastTick || now - tick < 250_000_000L
                        || (retry != 0 && now - retry < 0)) continue;
                Thread target = server;
                if (target == null || worker != Thread.currentThread()) return;
                lastTick = tick;
                if (!StallCaptureGate.enter(now,now-tick)) {
                    retry=now+2_000_000_000L;
                    RadarAddonMod.LOGGER.warn("[TickStall] elapsedMs={} captureSkipped=pressure_or_busy", (now-tick)/1_000_000L);
                    continue;
                }
                StringBuilder report;
                try {
                    if (started!=tick || worker!=Thread.currentThread()) continue;
                    report = new StringBuilder(2048);
                    report.append(FlightLuaTask.status());
                    append(report, target, 36);
                    if (PAIRED && started == tick && System.nanoTime() - now < 5_000_000L) {
                        // Enumerate live references only. Never collect stacks of unrelated threads.
                        long lua = FlightLuaTask.activeWorker();
                        ThreadGroup root = target.getThreadGroup();
                        if (root == null) return;
                        while (root.getParent() != null) root = root.getParent();
                        Thread[] candidates = new Thread[1024];
                        int n = root.enumerate(candidates, true);
                        boolean physics = false;
                        for (int i = 0; i < n && started == tick && System.nanoTime() - now < 5_000_000L; ++i) {
                            Thread thread = candidates[i];
                            if (lua > 0 && thread.getId() == lua) append(report, thread, 20);
                            else if (!physics && thread.getName().startsWith("Physics thread")) {
                                append(report, thread, 16);
                                physics = true;
                            }
                        }
                    }
                } finally { StallCaptureGate.leave(now,System.nanoTime()); }
                long end = System.nanoTime();
                retry = end + cooldown(end - now);
                if (worker != Thread.currentThread()) return;
                if (started == tick)
                    RadarAddonMod.LOGGER.warn("[TickStall] elapsedMs={} captureUs={}{}", (now-tick)/1_000_000L, (end-now)/1000, report);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            RadarAddonMod.LOGGER.warn("[TickStall] sampling unavailable for this session", failure);
        }
    }

    private static void append(StringBuilder out, Thread target, int limit) {
        out.append('\n').append(target.getName()).append(' ').append(target.getState());
        StackTraceElement[] stack = target.getStackTrace();
        for (int i = 0; i < Math.min(stack.length, limit); i++) out.append("\n  at ").append(stack[i]);
    }
}
