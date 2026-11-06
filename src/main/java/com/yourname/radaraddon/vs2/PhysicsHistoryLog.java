package com.yourname.radaraddon.vs2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Spark 风格物理历史：约 6 小时环缓采样 + 卡顿瞬间嫌疑快照，便于溯源。
 * <ul>
 *   <li>采样间隔 5s：PhysTPS / 岛峰 / 分岛预 / Flush / 活跃船 / 严重度</li>
 *   <li>卡顿事件：PhysTPS&lt;45 或相对滚动均值骤降 ≥8，冷却 90s</li>
 * </ul>
 */
public final class PhysicsHistoryLog {

    public static final long WINDOW_MS = 6L * 60L * 60L * 1000L;
    public static final long SAMPLE_INTERVAL_MS = 5_000L;
    private static final int MAX_SAMPLES = (int) (WINDOW_MS / SAMPLE_INTERVAL_MS) + 8; // ~4320
    private static final int MAX_INCIDENTS = 96;
    private static final long INCIDENT_COOLDOWN_MS = 90_000L;
    private static final float LAG_TPS = 45f;
    private static final float DROP_DELTA = 8f;

    public record Sample(
            long t,
            float tps,
            float islandMs,
            float preMs,
            int flush,
            int active,
            int sev
    ) {}

    public record SuspectBrief(
            long id,
            String name,
            String tag,
            float score,
            int f,
            int tq,
            long close,
            boolean hot,
            boolean island
    ) {}

    public record Incident(
            long t,
            float tps,
            float islandMs,
            long hotShip,
            String verdict,
            List<SuspectBrief> suspects
    ) {}

    /** 下发给 GUI 的视图（降采样折线 + 最近事件） */
    public record ReportView(
            List<Sample> chart,
            List<Incident> incidents,
            int sampleCount,
            int incidentCount,
            long fromMs,
            long toMs,
            String exportHint
    ) {
        public void write(net.minecraft.network.FriendlyByteBuf buf) {
            buf.writeVarInt(Math.min(240, chart.size()));
            for (int i = 0; i < Math.min(240, chart.size()); i++) {
                Sample s = chart.get(i);
                buf.writeLong(s.t());
                buf.writeFloat(s.tps());
                buf.writeFloat(s.islandMs());
                buf.writeFloat(s.preMs());
                buf.writeVarInt(s.flush());
                buf.writeVarInt(s.active());
                buf.writeByte(s.sev());
            }
            buf.writeVarInt(Math.min(32, incidents.size()));
            for (int i = 0; i < Math.min(32, incidents.size()); i++) {
                writeIncident(buf, incidents.get(i));
            }
            buf.writeVarInt(sampleCount);
            buf.writeVarInt(incidentCount);
            buf.writeLong(fromMs);
            buf.writeLong(toMs);
            buf.writeUtf(PhysicsTelemetry.clipUtf(exportHint, 160), 160);
        }

        public static ReportView read(net.minecraft.network.FriendlyByteBuf buf) {
            int n = buf.readVarInt();
            List<Sample> chart = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                chart.add(new Sample(buf.readLong(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readVarInt(), buf.readVarInt(), buf.readByte() & 0xFF));
            }
            int ic = buf.readVarInt();
            List<Incident> incidents = new ArrayList<>(ic);
            for (int i = 0; i < ic; i++) incidents.add(readIncident(buf));
            return new ReportView(chart, incidents, buf.readVarInt(), buf.readVarInt(),
                    buf.readLong(), buf.readLong(), buf.readUtf(160));
        }

        private static void writeIncident(net.minecraft.network.FriendlyByteBuf buf, Incident in) {
            buf.writeLong(in.t());
            buf.writeFloat(in.tps());
            buf.writeFloat(in.islandMs());
            buf.writeLong(in.hotShip());
            buf.writeUtf(PhysicsTelemetry.clipUtf(in.verdict(), 160), 160);
            List<SuspectBrief> ss = in.suspects() == null ? List.of() : in.suspects();
            buf.writeVarInt(Math.min(6, ss.size()));
            for (int i = 0; i < Math.min(6, ss.size()); i++) {
                SuspectBrief s = ss.get(i);
                buf.writeLong(s.id());
                buf.writeUtf(PhysicsTelemetry.clipUtf(s.name(), 32), 32);
                buf.writeUtf(PhysicsTelemetry.clipUtf(s.tag(), 48), 48);
                buf.writeFloat(s.score());
                buf.writeVarInt(s.f());
                buf.writeVarInt(s.tq());
                buf.writeLong(s.close());
                buf.writeBoolean(s.hot());
                buf.writeBoolean(s.island());
            }
        }

        private static Incident readIncident(net.minecraft.network.FriendlyByteBuf buf) {
            long t = buf.readLong();
            float tps = buf.readFloat();
            float islandMs = buf.readFloat();
            long hotShip = buf.readLong();
            String verdict = buf.readUtf(160);
            int n = buf.readVarInt();
            List<SuspectBrief> ss = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                ss.add(new SuspectBrief(buf.readLong(), buf.readUtf(32), buf.readUtf(48),
                        buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readLong(),
                        buf.readBoolean(), buf.readBoolean()));
            }
            return new Incident(t, tps, islandMs, hotShip, verdict, ss);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Sample> SAMPLES = new CopyOnWriteArrayList<>();
    private static final List<Incident> INCIDENTS = new CopyOnWriteArrayList<>();
    private static final Object WRITE_LOCK = new Object();
    private static final AtomicReference<PersistData> PENDING_SAVE = new AtomicReference<>();
    private static final AtomicBoolean SAVE_QUEUED = new AtomicBoolean();
    private static final ExecutorService SAVE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "radaraddon-physhist-save");
        t.setDaemon(true);
        return t;
    });
    private static volatile long lastSaveWarnMs;
    private static volatile long lastSampleMs;
    private static volatile long lastIncidentMs;
    private static volatile long lastSaveMs;
    private static volatile float rollingTps = 60f;
    private static volatile boolean loaded;

    private PhysicsHistoryLog() {}

    /** 最近一次卡顿快照里的嫌疑船，没有则 0。世界遥测 hitch 只读这个，不再扫船。 */
    public static long lastHotShipId() {
        if (INCIDENTS.isEmpty()) return 0L;
        return INCIDENTS.get(INCIDENTS.size() - 1).hotShip();
    }

    public static void ensureLoaded() {
        if (loaded) return;
        synchronized (PhysicsHistoryLog.class) {
            if (loaded) return;
            load();
            loaded = true;
        }
    }

    /** 由诊断 tick 调用（已有 5 game-tick 节流）；内部再按墙钟 5s 采样 */
    public static void onTelemetry(ServerLevel level, PhysicsTelemetrySnap snap) {
        if (snap == null) return;
        ensureLoaded();
        long now = System.currentTimeMillis();
        prune(now);
        if (now - lastSampleMs < SAMPLE_INTERVAL_MS) {
            maybeIncident(now, snap); // 仍可在窗口内检测卡顿
            return;
        }
        lastSampleMs = now;
        if (snap.physTps() < 0) {
            maybeIncident(now, snap);
            return;
        }
        float tps = (float) snap.physTps();
        rollingTps = rollingTps * 0.92f + tps * 0.08f;
        Sample s = new Sample(
                now,
                tps,
                (float) (snap.islandStepNsMax() / 1.0e6),
                (float) (snap.worldPreNs() / 1.0e6),
                snap.forceFlushHits(),
                snap.activeCount(),
                snap.severity().ordinal());
        SAMPLES.add(s);
        while (SAMPLES.size() > MAX_SAMPLES) SAMPLES.remove(0);
        maybeIncident(now, snap);
        if (now - lastSaveMs > 300_000L) {
            lastSaveMs = now;
            saveAsync();
        }
    }

    /** Dedicated-safe: record PhysTPS without the heavy per-ship telemetry scan. */
    public static void onPipelineSample(VsPipelineMetrics m) {
        onPipelineSample(m, null);
    }

    /**
     * Light sampler. PERF-PHYS 11-06: with the server given, an incident also names ships (PhysLowTpsSuspects / PhysSuspectRank: heavy
     * dynamic bodies, heavy hulls parked in TAOV's pool, most-pushed bodies) with id, blueprint, mass, voxel bound, Y and nearest player;
     * the line also goes to the server log. The ship scan only runs for an incident (at most every 90 s). Server thread.
     */
    public static void onPipelineSample(VsPipelineMetrics m, MinecraftServer server) {
        if (m == null || !m.hooked() || m.tps() < 0) return;
        ensureLoaded();
        long now = System.currentTimeMillis();
        prune(now);
        if (now - lastSampleMs < SAMPLE_INTERVAL_MS) return;
        lastSampleMs = now;
        float tps = (float) m.tps();
        rollingTps = rollingTps * 0.92f + tps * 0.08f;
        int sev = tps < 30 ? 3 : tps < 45 ? 2 : tps < 55 ? 1 : 0;
        SAMPLES.add(new Sample(now, tps, 0f, 0f, 0, 0, sev));
        while (SAMPLES.size() > MAX_SAMPLES) SAMPLES.remove(0);
        java.util.Map<Long, Integer> forces = server == null ? null : PhysLowTpsSuspects.forceWindow();
        if (tps < LAG_TPS || (rollingTps - tps) >= DROP_DELTA) {
            if (now - lastIncidentMs >= INCIDENT_COOLDOWN_MS) {
                lastIncidentMs = now;
                List<SuspectBrief> briefs = new ArrayList<>();
                long hot = 0L;
                String verdict = String.format(Locale.ROOT, "PhysTPS %.1f（轻量采样） voxelChunks=%d", tps, m.voxels());
                if (server != null) {
                    try {
                        List<PhysSuspectRow> picked = PhysSuspectRank.pick(PhysLowTpsSuspects.collect(server, forces));
                        for (PhysSuspectRow r : picked) {
                            briefs.add(new SuspectBrief(r.id(), trim(r.name(), 24), PhysSuspectRank.tag(r),
                                    (float) (r.massKg() / 1000.0), r.forces(), 0, 0L, false, false));
                        }
                        if (!picked.isEmpty()) {
                            hot = picked.get(0).id();
                            com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[vsphys] PhysTPS {} (light sampler, {} voxel chunks): suspects {}",
                                    String.format(Locale.ROOT, "%.1f", tps), m.voxels(), PhysSuspectRank.line(picked));
                        }
                    } catch (RuntimeException e) {
                        verdict += " (suspect scan failed: " + e.getClass().getSimpleName() + ")";
                    }
                }
                INCIDENTS.add(new Incident(now, tps, 0f, hot, verdict, briefs));
                while (INCIDENTS.size() > MAX_INCIDENTS) INCIDENTS.remove(0);
            }
        }
        if (now - lastSaveMs > 300_000L) {
            lastSaveMs = now;
            saveAsync();
        }
    }

    private static void maybeIncident(long now, PhysicsTelemetrySnap snap) {
        if (snap.physTps() < 0) return;
        float tps = (float) snap.physTps();
        boolean lag = tps < LAG_TPS || (rollingTps - tps) >= DROP_DELTA;
        if (!lag) return;
        if (now - lastIncidentMs < INCIDENT_COOLDOWN_MS) return;
        lastIncidentMs = now;
        List<SuspectBrief> briefs = new ArrayList<>();
        for (var sh : snap.topSuspects()) {
            if (briefs.size() >= 5) break;
            if (sh.frozen() && !sh.inducerHot() && !sh.islandHot()) continue;
            briefs.add(new SuspectBrief(
                    sh.id(), trim(sh.name(), 24), sh.riskTag(), (float) sh.suspectScore(),
                    sh.forceHits(), sh.torqueHits(), sh.closeWith(),
                    sh.inducerHot(), sh.islandHot()));
        }
        // 若过滤后太少，放宽取前 5
        if (briefs.size() < 2) {
            briefs.clear();
            for (var sh : snap.topSuspects()) {
                if (briefs.size() >= 5) break;
                briefs.add(new SuspectBrief(
                        sh.id(), trim(sh.name(), 24), sh.riskTag(), (float) sh.suspectScore(),
                        sh.forceHits(), sh.torqueHits(), sh.closeWith(),
                        sh.inducerHot(), sh.islandHot()));
            }
        }
        String verdict = snap.verdict() == null ? "" : trim(snap.verdict(), 120);
        Incident in = new Incident(now, tps,
                (float) (snap.islandStepNsMax() / 1.0e6),
                snap.hottestIslandShipId(), verdict, briefs);
        INCIDENTS.add(in);
        while (INCIDENTS.size() > MAX_INCIDENTS) INCIDENTS.remove(0);
        saveAsync();
    }

    public static ReportView viewForGui() {
        ensureLoaded();
        long now = System.currentTimeMillis();
        prune(now);
        List<Sample> raw = new ArrayList<>(SAMPLES);
        List<Sample> chart = downsample(raw, 180);
        List<Incident> recent = new ArrayList<>();
        for (int i = INCIDENTS.size() - 1; i >= 0 && recent.size() < 24; i--) {
            recent.add(INCIDENTS.get(i));
        }
        long from = raw.isEmpty() ? now - WINDOW_MS : raw.get(0).t();
        long to = raw.isEmpty() ? now : raw.get(raw.size() - 1).t();
        return new ReportView(chart, recent, raw.size(), INCIDENTS.size(), from, to,
                "导出: /vsphys report 或诊断台「导出报告」→ config/radaraddon/");
    }

    /**
     * 近窗 vs 前窗 PhysTPS 均值差（约各 windowSec 秒）。
     * 样本不足时返回 {@link Double#NaN}。
     */
    public static double recentTpsDelta(int windowSec) {
        ensureLoaded();
        int need = Math.max(2, windowSec / (int) (SAMPLE_INTERVAL_MS / 1000L));
        if (SAMPLES.size() < need * 2) return Double.NaN;
        int n = SAMPLES.size();
        double recent = avgTps(SAMPLES, n - need, n);
        double prior = avgTps(SAMPLES, n - need * 2, n - need);
        if (Double.isNaN(recent) || Double.isNaN(prior)) return Double.NaN;
        return recent - prior;
    }

    public static String recentTpsDeltaText(int windowSec) {
        double d = recentTpsDelta(windowSec);
        if (Double.isNaN(d)) return "对比样本不足（再等约" + (windowSec * 2) + "秒）";
        return String.format(Locale.ROOT, "近%ds相对前%ds PhysTPS %+.1f", windowSec, windowSec, d);
    }

    private static double avgTps(List<Sample> list, int from, int to) {
        double sum = 0;
        int n = 0;
        for (int i = Math.max(0, from); i < Math.min(list.size(), to); i++) {
            float t = list.get(i).tps();
            if (t < 0) continue;
            sum += t;
            n++;
        }
        return n == 0 ? Double.NaN : sum / n;
    }

    /** 写出人类可读 + JSON 报告，返回路径提示 */
    public static String exportReport(MinecraftServer server) {
        ensureLoaded();
        long now = System.currentTimeMillis();
        prune(now);
        try {
            Path dir = FMLPaths.CONFIGDIR.get().resolve("radaraddon");
            Files.createDirectories(dir);
            String stamp = String.format(Locale.ROOT, "%tY%<tm%<td_%<tH%<tM%<tS", now);
            Path json = dir.resolve("phys_report_" + stamp + ".json");
            Path txt = dir.resolve("phys_report_" + stamp + ".txt");
            PersistData data = new PersistData();
            data.samples = new ArrayList<>(SAMPLES);
            data.incidents = new ArrayList<>(INCIDENTS);
            data.exportedAt = now;
            try (Writer w = Files.newBufferedWriter(json)) {
                GSON.toJson(data, w);
            }
            StringBuilder sb = new StringBuilder();
            sb.append("RadarAddon Phys Report\n");
            sb.append("window≈6h samples=").append(SAMPLES.size())
                    .append(" incidents=").append(INCIDENTS.size()).append('\n');
            sb.append("exported=").append(stamp).append("\n\n");
            sb.append("=== LAG INCIDENTS (newest first) ===\n");
            for (int i = INCIDENTS.size() - 1; i >= 0; i--) {
                Incident in = INCIDENTS.get(i);
                sb.append(String.format(Locale.ROOT,
                        "[%tF %<tT] PhysTPS=%.1f islandPeak=%.2fms hotShip=#%d\n  %s\n",
                        in.t(), in.tps(), in.islandMs(), in.hotShip(), in.verdict()));
                for (SuspectBrief s : in.suspects()) {
                    sb.append(String.format(Locale.ROOT,
                            "  - #%d %s [%s] score=%.0f F=%d T=%d close=#%d%s%s\n",
                            s.id(), s.name(), s.tag(), s.score(), s.f(), s.tq(), s.close(),
                            s.hot() ? " HOT" : "", s.island() ? " ISLAND" : ""));
                }
            }
            sb.append("\n=== SERIES SUMMARY ===\n");
            if (!SAMPLES.isEmpty()) {
                float min = 999, max = 0, sum = 0;
                int n = 0;
                for (Sample s : SAMPLES) {
                    if (s.tps() < 0) continue;
                    min = Math.min(min, s.tps());
                    max = Math.max(max, s.tps());
                    sum += s.tps();
                    n++;
                }
                if (n > 0) {
                    sb.append(String.format(Locale.ROOT, "PhysTPS min=%.1f avg=%.1f max=%.1f (n=%d)\n",
                            min, sum / n, max, n));
                }
            }
            Files.writeString(txt, sb.toString());
            saveQuiet(); // 同步环缓文件
            return "§a已导出:\n§f" + json.toAbsolutePath() + "\n§f" + txt.toAbsolutePath();
        } catch (Exception e) {
            return "§c导出失败: " + e.getMessage();
        }
    }

    /** Synchronous save (server stop, export). */
    public static void saveQuiet() {
        writeRing(snapshotData());
    }

    /**
     * Periodic / incident save: snapshot on the caller, pretty-print and write on a background thread (the 6 h ring
     * is ~660 KB, 20-40 ms on the server thread every 5 min, review 10-21). Latest snapshot wins.
     */
    private static void saveAsync() {
        PENDING_SAVE.set(snapshotData());
        if (SAVE_QUEUED.compareAndSet(false, true)) {
            SAVE_EXECUTOR.execute(() -> {
                SAVE_QUEUED.set(false);
                PersistData d = PENDING_SAVE.getAndSet(null);
                if (d != null) writeRing(d);
            });
        }
    }

    private static PersistData snapshotData() {
        PersistData data = new PersistData();
        data.samples = new ArrayList<>(SAMPLES);
        data.incidents = new ArrayList<>(INCIDENTS);
        data.exportedAt = System.currentTimeMillis();
        return data;
    }

    /** Temp file then move: a crash mid-write keeps the previous ring instead of an empty one. */
    private static void writeRing(PersistData data) {
        synchronized (WRITE_LOCK) {
            try {
                Path dir = FMLPaths.CONFIGDIR.get().resolve("radaraddon");
                Files.createDirectories(dir);
                Path ring = dir.resolve("phys_history_ring.json");
                Path tmp = dir.resolve("phys_history_ring.json.tmp");
                try (Writer w = Files.newBufferedWriter(tmp)) {
                    GSON.toJson(data, w);
                }
                try {
                    Files.move(tmp, ring, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, ring, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (Exception e) {
                long now = System.currentTimeMillis();
                if (now - lastSaveWarnMs > 600_000L) {
                    lastSaveWarnMs = now;
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[vsphys] physics history save failed: {}", e.toString());
                }
            }
        }
    }

    private static void load() {
        try {
            Path ring = FMLPaths.CONFIGDIR.get().resolve("radaraddon").resolve("phys_history_ring.json");
            if (!Files.isRegularFile(ring)) return;
            try (Reader r = Files.newBufferedReader(ring)) {
                PersistData data = GSON.fromJson(r, PersistData.class);
                if (data == null) return;
                long now = System.currentTimeMillis();
                if (data.samples != null) {
                    for (Sample s : data.samples) {
                        if (s != null && now - s.t() <= WINDOW_MS) SAMPLES.add(s);
                    }
                }
                if (data.incidents != null) {
                    for (Incident in : data.incidents) {
                        if (in != null && now - in.t() <= WINDOW_MS) INCIDENTS.add(in);
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    private static void prune(long now) {
        long cut = now - WINDOW_MS;
        SAMPLES.removeIf(s -> s.t() < cut);
        INCIDENTS.removeIf(in -> in.t() < cut);
    }

    private static List<Sample> downsample(List<Sample> raw, int maxPoints) {
        if (raw.size() <= maxPoints) return new ArrayList<>(raw);
        List<Sample> out = new ArrayList<>(maxPoints);
        double step = (double) (raw.size() - 1) / (maxPoints - 1);
        for (int i = 0; i < maxPoints; i++) {
            int idx = (int) Math.round(i * step);
            out.add(raw.get(Math.min(raw.size() - 1, idx)));
        }
        return out;
    }

    private static String trim(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n - 1) + "…";
    }

    /** Gson DTO */
    private static final class PersistData {
        @SerializedName("samples")
        List<Sample> samples;
        @SerializedName("incidents")
        List<Incident> incidents;
        @SerializedName("exportedAt")
        long exportedAt;
    }
}
