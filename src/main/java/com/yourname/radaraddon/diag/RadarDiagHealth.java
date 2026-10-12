package com.yourname.radaraddon.diag;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 预先分配的耗时环。折叠和采样在 radar-diag 线程。 */
public final class RadarDiagHealth {

    static final int LEN = 6000;
    private static final long[] RING = new long[LEN];
    private static final long[] SLOW_T = new long[8];
    private static final long[] SLOW_NS = new long[8];
    private static final long[] SCRATCH = new long[LEN];
    private static volatile int ringAt;
    private static volatile int filled;
    private static long tickStart;
    private static int slowN;
    private static int slowMinute = -1;
    private static int slowMinuteCount;
    private static final Object SLOW = new Object();
    private static volatile long serverThreadId;
    static volatile String lastSummary = "{}";

    private RadarDiagHealth() {}

    public static void markStart() {
        tickStart = System.nanoTime();
    }

    public static void markEnd(long gameTime) {
        long t0 = tickStart;
        if (t0 == 0L) return;
        long dt = System.nanoTime() - t0;
        tickStart = 0L;
        if (serverThreadId == 0L) serverThreadId = Thread.currentThread().getId();
        int i = ringAt;
        RING[i] = dt;
        ringAt = i + 1 == LEN ? 0 : i + 1;
        if (filled < LEN) filled++;
        if (dt > 50_000_000L) noteSlow(gameTime, dt);
    }

    private static void noteSlow(long gameTime, long dt) {
        synchronized (SLOW) {
        int minute = (int) (System.currentTimeMillis() / 60_000L);
        if (minute != slowMinute) {
            slowMinute = minute;
            slowMinuteCount = 0;
            slowN = 0;
        }
        if (slowMinuteCount >= 8 || slowN >= SLOW_T.length) return;
        slowMinuteCount++;
        SLOW_T[slowN] = gameTime;
        SLOW_NS[slowN] = dt;
        slowN++;
        }
    }

    public static void fold() {
        double cpuProc = -1;
        double cpuSys = -1;
        try {
            OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
                cpuProc = sun.getProcessCpuLoad();
                cpuSys = sun.getCpuLoad();
            }
        } catch (Throwable ignored) {}
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long gcCount = 0;
        long gcMs = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            if (gc.getCollectionCount() > 0) gcCount += gc.getCollectionCount();
            if (gc.getCollectionTime() > 0) gcMs += gc.getCollectionTime();
        }
        long disk = -1;
        try {
            disk = Files.getFileStore(net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get()).getUsableSpace();
        } catch (Throwable ignored) {}
        StringBuilder sb = new StringBuilder(640);
        sb.append('{');
        field(sb, "ts", System.currentTimeMillis(), false);
        window(sb, "s5", 100);
        window(sb, "s10", 200);
        window(sb, "m1", 1200);
        window(sb, "m5", 6000);
        field(sb, "cpuProcess", cpuProc, true);
        field(sb, "cpuSystem", cpuSys, true);
        field(sb, "heapUsed", heap.getUsed(), true);
        field(sb, "heapMax", heap.getMax(), true);
        field(sb, "gcCount", gcCount, true);
        field(sb, "gcTimeMs", gcMs, true);
        field(sb, "diskFree", disk, true);
        sb.append(",\"slow\":[");
        synchronized (SLOW) {
            int n = slowN;
            for (int i = 0; i < n; i++) {
                if (i > 0) sb.append(',');
                sb.append("{\"t\":").append(SLOW_T[i]).append(",\"ms\":");
                sb.append(String.format(Locale.ROOT, "%.2f", SLOW_NS[i] / 1_000_000.0)).append('}');
            }
            slowN = 0;
        }
        sb.append("]}");
        String line = sb.toString();
        lastSummary = line;
        append(line);
    }

    private static void window(StringBuilder sb, String name, int ticks) {
        int n = Math.min(ticks, filled);
        sb.append(",\"").append(name).append("\":{");
        if (n <= 0) {
            sb.append("\"tps\":0,\"msptMin\":0,\"msptMed\":0,\"msptP95\":0,\"msptMax\":0}");
            return;
        }
        int end = ringAt;
        long sum = 0;
        for (int i = 0; i < n; i++) {
            int idx = end - n + i;
            if (idx < 0) idx += LEN;
            long v = RING[idx];
            SCRATCH[i] = v;
            sum += v;
        }
        java.util.Arrays.sort(SCRATCH, 0, n);
        double avgMs = (sum / (double) n) / 1_000_000.0;
        double tps = avgMs <= 0.01 ? 20 : Math.min(20.0, 1000.0 / avgMs);
        field(sb, "tps", tps, false);
        field(sb, "msptMin", SCRATCH[0] / 1_000_000.0, true);
        field(sb, "msptMed", SCRATCH[n / 2] / 1_000_000.0, true);
        field(sb, "msptP95", SCRATCH[Math.min(n - 1, (n - 1) * 95 / 100)] / 1_000_000.0, true);
        field(sb, "msptMax", SCRATCH[n - 1] / 1_000_000.0, true);
        sb.append('}');
    }

    private static void field(StringBuilder sb, String key, double v, boolean comma) {
        if (comma) sb.append(',');
        sb.append('"').append(key).append("\":");
        if (Double.isNaN(v) || Double.isInfinite(v)) sb.append("-1");
        else sb.append(String.format(Locale.ROOT, "%.3f", v));
    }

    private static void field(StringBuilder sb, String key, long v, boolean comma) {
        if (comma) sb.append(',');
        sb.append('"').append(key).append("\":").append(v);
    }

    private static void append(String line) {
        try {
            Path dir = RadarDiagFiles.debugDir();
            Files.createDirectories(dir);
            Path file = dir.resolve("health.jsonl");
            rotate(file, 4L * 1024L * 1024L);
            Files.writeString(file, line + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {}
    }

    public static void rotate(Path file, long limit) {
        try {
            if (!Files.exists(file) || Files.size(file) < limit) return;
            Path bak = file.resolveSibling(file.getFileName().toString() + ".1");
            Files.move(file, bak, StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable ignored) {}
    }

    public static void profile(Path out) {
        long id = serverThreadId;
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        Map<String, int[]> counts = new HashMap<>();
        long end = System.currentTimeMillis() + 20_000L;
        int samples = 0;
        while (System.currentTimeMillis() < end) {
            if (id != 0L) {
                ThreadInfo info = bean.getThreadInfo(id, 16);
                if (info != null && info.getStackTrace() != null) {
                    samples++;
                    StringBuilder key = new StringBuilder(160);
                    StackTraceElement[] st = info.getStackTrace();
                    int lim = Math.min(12, st.length);
                    for (int i = 0; i < lim; i++) {
                        if (i > 0) key.append(';');
                        key.append(st[i].getClassName()).append('.').append(st[i].getMethodName());
                    }
                    int[] n = counts.computeIfAbsent(key.toString(), k -> new int[1]);
                    n[0]++;
                }
            }
            try {
                Thread.sleep(10L);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        List<Map.Entry<String, int[]>> rows = new ArrayList<>(counts.entrySet());
        rows.sort(Comparator.comparingInt((Map.Entry<String, int[]> e) -> e.getValue()[0]).reversed());
        StringBuilder sb = new StringBuilder(4096);
        sb.append("samples=").append(samples).append(" thread=").append(id).append('\n');
        int shown = Math.min(40, rows.size());
        for (int i = 0; i < shown; i++) {
            sb.append(rows.get(i).getValue()[0]).append('\t').append(rows.get(i).getKey()).append('\n');
        }
        try {
            if (out.getParent() != null) Files.createDirectories(out.getParent());
            Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {}
    }
}
