package com.yourname.radaraddon.diag.hitch;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * One /hitch recording (user 10-22: "你能做个检测掉帧类似spark的报告吗"): frame times and server tick times for the whole
 * session, and for every frame / tick over its threshold the stack samples of exactly that window. The report goes to
 * radaraddon/hitch/hitch-*.txt and into latest.log. Client frames are recorded by HitchClient, server ticks by HitchServerHook
 * (the integrated server shares this JVM).
 */
public final class HitchSession {
    private static volatile boolean on;
    private static double frameLimit = 50, tickLimit = 100;
    private static long startedNs, gcAtStart;
    private static HitchStats render = new HitchStats(), server = new HitchStats();
    private static final int[] FRAME_BINS = new int[2002];
    private static long frames, ticks;
    private static double frameSum, frameMax, tickSum, tickMax;
    private static int logged;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss"), FILE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    /**
     * The report file, named when recording starts and rewritten every AUTOSAVE_S seconds by a daemon thread and once more by a shutdown
     * hook (user 10-24: the game crashed and the whole recording was lost, it was only written on /hitch stop). A hard crash loses at
     * most the last AUTOSAVE_S seconds.
     */
    private static Path file;
    private static Thread autosave;
    private static boolean hooked;
    static final long AUTOSAVE_S = 30;

    private HitchSession() {}

    public static boolean on() { return on; }
    public static double frameLimit() { return frameLimit; }
    public static double tickLimit() { return tickLimit; }

    public static synchronized void start(Thread renderThread, double frameMs, double tickMs) {
        frameLimit = frameMs;
        tickLimit = tickMs;
        render = new HitchStats();
        server = new HitchStats();
        java.util.Arrays.fill(FRAME_BINS, 0);
        frames = ticks = 0;
        frameSum = frameMax = tickSum = tickMax = 0;
        logged = 0;
        // Load what the first report line needs now, or that class loading lands in the next frame and blames the recorder.
        String.format(Locale.ROOT, "%6.0f %.1f%%", 1.0, 1.0);
        LocalDateTime.now().format(CLOCK);
        startedNs = System.nanoTime();
        gcAtStart = gcMillis();
        HitchSampler.start(renderThread);
        file = null;
        try {
            Path dir = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("hitch");
            Files.createDirectories(dir);
            file = dir.resolve("hitch-" + LocalDateTime.now().format(FILE) + ".txt");
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[Hitch] report folder not created: {}", e.toString());
        }
        on = true;
        if (!hooked) {
            hooked = true;
            Runtime.getRuntime().addShutdownHook(new Thread(HitchSession::saveRunning, "radaraddon-hitch-shutdown"));
        }
        Thread t = new Thread(HitchSession::autosaveLoop, "radaraddon-hitch-autosave");
        t.setDaemon(true);
        autosave = t;
        t.start();
    }

    /** The autosave thread: the running report to its file every AUTOSAVE_S seconds until recording stops. */
    private static void autosaveLoop() {
        Thread me = Thread.currentThread();
        while (true) {
            try {
                Thread.sleep(AUTOSAVE_S * 1000);
            } catch (InterruptedException e) {
                return;
            }
            if (autosave != me || !on) return;
            saveRunning();
        }
    }

    /** Writes the report so far (recording carries on); used by the autosave thread and the shutdown hook. */
    private static void saveRunning() {
        String report;
        Path to;
        synchronized (HitchSession.class) {
            if (!on || file == null) return;
            report = "（记录中，自动保存于 " + LocalDateTime.now().format(CLOCK) + "；/hitch stop 后为最终版。游戏崩溃时这就是最后一份）\n" + report();
            to = file;
        }
        write(to, report);
    }

    /** Writes through a temporary file and a move, so a crash mid-write never leaves a half file in place of the last good one. */
    private static boolean write(Path to, String text) {
        try {
            Path tmp = to.resolveSibling(to.getFileName() + ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            RadarAddonMod.LOGGER.warn("[Hitch] report file not written: {}", e.toString());
            return false;
        }
    }

    /** Total GC time of this JVM so far (ms). */
    public static long gcMillis() {
        long t = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) t += Math.max(0, gc.getCollectionTime());
        return t;
    }

    public static synchronized void frame(double ms) {
        if (!on) return;
        frames++;
        frameSum += ms;
        frameMax = Math.max(frameMax, ms);
        FRAME_BINS[(int) Math.min(FRAME_BINS.length - 1, Math.max(0, ms))]++;
    }

    public static synchronized void tick(double ms) {
        if (!on) return;
        ticks++;
        tickSum += ms;
        tickMax = Math.max(tickMax, ms);
    }

    public static synchronized void renderHitch(long from, long to, double ms, double gc, String context) {
        if (!on) return;
        String ctx = LocalDateTime.now().format(CLOCK) + " " + context;
        render.add(HitchSampler.render(from, to), ms, gc, ctx);
        log("客户端掉帧", render, ms, gc, ctx);
    }

    public static synchronized void serverHitch(long from, long to, double ms, double gc, String context) {
        if (!on) return;
        String ctx = LocalDateTime.now().format(CLOCK) + " " + context;
        server.add(HitchSampler.server(from, to), ms, gc, ctx);
        log("服务端卡顿", server, ms, gc, ctx);
    }

    private static void log(String what, HitchStats s, double ms, double gc, String ctx) {
        if (logged++ >= 80) return;
        String line = (String) s.worst.stream().filter(w -> (double) w[0] == ms).findFirst().map(w -> w[1]).orElse(String.format(Locale.ROOT, "%.0fms GC %.0fms %s", ms, gc, ctx));
        RadarAddonMod.LOGGER.info("[Hitch] {} {}", what, line.trim());
    }

    /** Stops recording, writes the report file and the log copy; returns the report path (null if it could not be written). */
    public static synchronized Path stop() {
        if (!on) return null;
        on = false;
        Thread t = autosave;
        autosave = null;
        if (t != null) t.interrupt();
        HitchSampler.stop();
        String report = report();
        RadarAddonMod.LOGGER.info("[Hitch] 报告\n{}", report);
        return file != null && write(file, report) ? file : null;
    }

    public static synchronized String status() {
        double secs = (System.nanoTime() - startedNs) / 1e9;
        return String.format(Locale.ROOT, "记录中 %.0f 秒：客户端 %d 帧，超过 %.0fms 的 %d 次（最长 %.0fms）；服务端超过 %.0fms 的 tick %d 次（最长 %.0fms）",
                secs, frames, frameLimit, render.windows, render.worstMs, tickLimit, server.windows, server.worstMs);
    }

    /** One line per side: the top owners of the slow windows. */
    public static synchronized String headline(boolean client) {
        HitchStats s = client ? render : server;
        if (s.samples == 0) return (client ? "客户端" : "服务端") + "：无超阈值记录";
        StringBuilder b = new StringBuilder(client ? "客户端掉帧主要在：" : "服务端卡顿主要在：");
        s.byMod.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(3)
                .forEach(e -> b.append(String.format(Locale.ROOT, "%s %.0f%%  ", e.getKey(), 100.0 * e.getValue() / s.samples)));
        return b.toString().trim();
    }

    private static String report() {
        StringBuilder out = new StringBuilder();
        double secs = (System.nanoTime() - startedNs) / 1e9;
        Runtime rt = Runtime.getRuntime();
        out.append("=== radaraddon 掉帧报告（/hitch，采样间隔 ").append(HitchSampler.INTERVAL_MS).append(" ms）===\n");
        out.append(String.format(Locale.ROOT, "时长 %.1f s；GC 合计 %d ms；内存 %d/%d MB%n", secs, gcMillis() - gcAtStart,
                (rt.totalMemory() - rt.freeMemory()) >> 20, rt.maxMemory() >> 20));
        if (frames > 0) {
            out.append(String.format(Locale.ROOT, "客户端：%d 帧，平均 %.1f FPS（%.1f ms），p50 %d ms，p95 %d ms，p99 %d ms，最长 %.0f ms；超过 %.0f ms 的帧 %d 次（%.2f%%）%n",
                    frames, 1000.0 * frames / Math.max(1, frameSum), frameSum / frames, pct(.5), pct(.95), pct(.99), frameMax,
                    frameLimit, render.windows, 100.0 * render.windows / frames));
        }
        if (ticks > 0) {
            out.append(String.format(Locale.ROOT, "服务端（单机内置）：%d tick，平均 %.1f ms，最长 %.0f ms；超过 %.0f ms 的 tick %d 次%n",
                    ticks, tickSum / ticks, tickMax, tickLimit, server.windows));
        }
        out.append('\n');
        render.write(out, "【客户端掉帧】超过 " + (int) frameLimit + " ms 的帧");
        out.append('\n');
        server.write(out, "【服务端卡顿】超过 " + (int) tickLimit + " ms 的 tick");
        return out.toString();
    }

    private static int pct(double q) {
        long want = (long) Math.ceil(frames * q), seen = 0;
        for (int i = 0; i < FRAME_BINS.length; i++) { seen += FRAME_BINS[i]; if (seen >= want) return i; }
        return FRAME_BINS.length - 1;
    }

    static Map<String, Integer> clientOwners() { return render.byMod; }
}
