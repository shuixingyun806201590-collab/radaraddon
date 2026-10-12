package com.yourname.radaraddon.debug;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import com.yourname.radaraddon.vs2.VsPipelineMetrics;

/**
 * Agent-facing NDJSON debug log. Writes to files, not the dedicated-server console.
 * <ul>
 *   <li>{@code <gamedir>/radaraddon/debug/agent.jsonl} — runtime only（禁止在 D: 根另建目录）</li>
 * </ul>
 * Rotate at 8MB. INFO is throttled; WARN/ERROR/ANOM always land (with a global cap).
 */
public final class AgentDebugLog {

    public static final String CAT_VSPHYS = "vsphys";
    public static final String CAT_MYSHIP = "myship";
    public static final String CAT_BUREAU = "bureau";
    public static final String CAT_BLUEPRINT = "blueprint";
    public static final String CAT_NET = "net";
    public static final String CAT_PHYS = "myship-phys";

    private static final long ROTATE_BYTES = 8L * 1024L * 1024L;
    private static final long INFO_THROTTLE_MS = 2000L;
    private static final int GLOBAL_CAP_PER_SEC = 48;
    private static final DateTimeFormatter ISO =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS").withZone(ZoneId.systemDefault());

    private static final AtomicBoolean ANNOUNCED = new AtomicBoolean();
    private static final AtomicLong WINDOW_START = new AtomicLong();
    private static final AtomicInteger WINDOW_COUNT = new AtomicInteger();
    private static final Map<String, Long> LAST_INFO = new ConcurrentHashMap<>();
    private static final Object LOCK = new Object();

    private static volatile Path gameFile;
    private static volatile double lastTps = -1;
    private static volatile boolean pipeAnnounced;
    private static volatile long lastHeartbeatMs;
    private static final Map<String, Long> LAST_ANOM = new ConcurrentHashMap<>();

    private AgentDebugLog() {}

    public static Path gameFile() {
        ensurePaths();
        return gameFile;
    }

    public static void info(String cat, String loc, String msg, String dataJson) {
        event(cat, "INFO", classify(msg), loc, msg, dataJson, null);
    }

    public static void warn(String cat, String loc, String err, String msg, String dataJson) {
        event(cat, "WARN", err == null || err.isBlank() ? classify(msg) : err, loc, msg, dataJson, null);
    }

    public static void anom(String cat, String loc, String err, String msg, String dataJson) {
        event(cat, "ANOM", err == null ? "ANOM" : err, loc, msg, dataJson, null);
    }

    public static void error(String cat, String loc, String err, String msg, Throwable t, String dataJson) {
        event(cat, "ERROR", err == null ? errType(t) : err, loc, msg, dataJson, t);
    }

    /** Classify an in-game op result (§-colored) and log it. */
    public static void op(String cat, String loc, ServerPlayer player, String result, String dataJson) {
        String stripped = strip(result);
        String err = classify(result);
        String lvl = "INFO";
        if (result != null) {
            if (result.contains("§c") || "DEPLOY_FAIL".equals(err) || "UNCAUGHT".equals(err)) lvl = "ERROR";
            else if (result.contains("§e") || err.endsWith("_FAIL") || "NOT_FOUND".equals(err)
                    || "CHEQUE_SHORT".equals(err) || "BIND_FULL".equals(err) || "PREREQ_LOCKED".equals(err)) {
                lvl = "WARN";
            }
        }
        String data = mergePlayer(player, dataJson);
        event(cat, lvl, err, loc, stripped, data, null);
    }

    public static void event(String cat, String lvl, String err, String loc, String msg, String dataJson, Throwable t) {
        try {
            if (!allow(lvl, cat, loc, err, msg)) return;
            ensurePaths();
            long now = System.currentTimeMillis();
            StringBuilder sb = new StringBuilder(256);
            sb.append('{');
            field(sb, "ts", now, false);
            field(sb, "iso", ISO.format(Instant.ofEpochMilli(now)), true);
            field(sb, "side", side(), true);
            field(sb, "cat", nz(cat, "?"), true);
            field(sb, "lvl", nz(lvl, "INFO"), true);
            field(sb, "err", nz(err, "OK"), true);
            field(sb, "loc", nz(loc, "?"), true);
            field(sb, "msg", clip(strip(msg), 240), true);
            sb.append(",\"data\":").append(dataJson == null || dataJson.isBlank() ? "{}" : dataJson);
            if (t != null) {
                field(sb, "ex", clip(errType(t) + ": " + t.toString(), 300), true);
                StackTraceElement[] st = t.getStackTrace();
                if (st != null && st.length > 0) {
                    field(sb, "at", clip(st[0].toString(), 200), true);
                }
            }
            sb.append("}\n");
            String line = sb.toString();
            synchronized (LOCK) {
                writeRotating(gameFile, line);
            }
            if (!"INFO".equals(lvl)) {
                WorldTelemetryCrumbs.push(now, cat, lvl, err, loc, msg);
                if ("ERROR".equals(lvl) || "ANOM".equals(lvl)) {
                    WorldTelemetry.appendWorldLine(line);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void vsphysSample(VsPipelineMetrics m, String path) {
        if (m == null) return;
        long now = System.currentTimeMillis();
        String data = "{\"hooked\":" + m.hooked()
                + ",\"tps\":" + num(m.tps())
                + ",\"run\":" + m.running()
                + ",\"voxels\":" + m.voxels()
                + ",\"path\":\"" + esc(path == null ? "?" : path) + "\"}";
        if (!m.hooked()) {
            if (anomDue("PIPE_MISSING", 60_000L)) {
                anom(CAT_VSPHYS, "samplePipeline", "PIPE_MISSING", "VS pipeline not hooked on this server", data);
            }
            return;
        }
        if (!pipeAnnounced) {
            pipeAnnounced = true;
            info(CAT_VSPHYS, "samplePipeline", "pipeline hooked", data);
        }
        if (m.tps() >= 0 && m.tps() < 45) {
            if (anomDue("PHYS_TPS_LOW", 15_000L)) {
                anom(CAT_VSPHYS, "samplePipeline", "PHYS_TPS_LOW",
                        String.format(Locale.ROOT, "PhysTPS %.1f", m.tps()), data);
            }
        } else if (!m.running() && m.tps() >= 0 && m.tps() < 1) {
            if (anomDue("PHYS_STOPPED", 30_000L)) {
                anom(CAT_VSPHYS, "samplePipeline", "PHYS_STOPPED", "physics running=false", data);
            }
        } else if (lastTps >= 0 && m.tps() >= 0 && Math.abs(m.tps() - lastTps) >= 8) {
            if (anomDue("PHYS_TPS_JUMP", 5_000L)) {
                anom(CAT_VSPHYS, "samplePipeline", "PHYS_TPS_JUMP",
                        String.format(Locale.ROOT, "PhysTPS %.1f -> %.1f", lastTps, m.tps()), data);
            }
        } else if (now - lastHeartbeatMs > 300_000L) {
            lastHeartbeatMs = now;
            info(CAT_VSPHYS, "samplePipeline", "heartbeat", data);
        }
        if (m.tps() >= 0) lastTps = m.tps();
    }

    public static String playerJson(ServerPlayer p) {
        if (p == null) return "{}";
        int cheque = 0;
        try {
            cheque = com.yourname.radaraddon.shipyard.ChequeCurrency.balanceInInventory(p.getInventory());
        } catch (Throwable ignored) {}
        int bound = 0;
        int vault = 0;
        try {
            var data = com.yourname.radaraddon.shipyard.ShipYardSavedData.get(p.server);
            var prof = data.profile(p.getUUID());
            bound = prof.boundCount();
            vault = prof.vaultUsed();
        } catch (Throwable ignored) {}
        return "{\"name\":\"" + esc(p.getGameProfile().getName())
                + "\",\"uuid\":\"" + p.getUUID()
                + "\",\"dim\":\"" + esc(String.valueOf(p.level().dimension().location()))
                + "\",\"xyz\":[" + (int) p.getX() + "," + (int) p.getY() + "," + (int) p.getZ()
                + "],\"op\":" + p.hasPermissions(2)
                + ",\"cheque\":" + cheque
                + ",\"bound\":" + bound
                + ",\"vault\":" + vault + "}";
    }

    public static String classify(String raw) {
        if (raw == null || raw.isBlank()) return "OK";
        String s = strip(raw);
        String l = s.toLowerCase(Locale.ROOT);
        if (s.contains("绑定已满")) return "BIND_FULL";
        if (s.contains("放出失败") || s.contains("组装失败") || s.contains("捕获失败") || s.contains("导出捕获失败")) {
            return "DEPLOY_FAIL";
        }
        if (s.contains("支票不足") || s.contains("绿宝石券不足") || s.contains("扣款失败")) return "CHEQUE_SHORT";
        if (s.contains("未安装绿宝石") || s.contains("支票物品未加载")) return "CHEQUE_MISSING";
        if (s.contains("前置")) return "PREREQ_LOCKED";
        if (s.contains("审查不通过") || s.contains("不通过") || s.contains("拒收") || s.contains("未登记")) {
            return "SCAN_REJECT";
        }
        if (s.contains("报价")) return "QUOTE_FAIL";
        if (s.contains("上传") || s.contains("分片") || s.contains("校验") || s.contains("NBT") || s.contains("超时")) {
            return "UPLOAD_FAIL";
        }
        if (s.contains("对战")) return "ARENA_BLOCK";
        if (s.contains("权限不足") || s.contains("权限")) return "PERM";
        if (s.contains("冷却")) return "COOLDOWN";
        if (s.contains("过期")) return "EXPIRED";
        if (s.contains("目录已满")) return "BUREAU_FULL";
        if (s.contains("找不到") || s.contains("不存在") || s.contains("无效玩家") || s.contains("无效")) return "NOT_FOUND";
        if (l.contains("protocol") || s.contains("版本一致") || s.contains("协议")) return "NET_PROTOCOL";
        if (s.contains("成功") || s.contains("已出库") || s.contains("已下单") || s.contains("已成立")
                || s.contains("已提交") || s.contains("已导出") || s.contains("通过") || s.contains("已支付")
                || s.contains("已开启") || s.contains("已关闭") || (raw.contains("§a") && !raw.contains("§c"))) {
            return "OK";
        }
        if (raw.contains("§c")) return "OP_FAIL";
        return "OK";
    }

    private static boolean anomDue(String err, long gapMs) {
        long now = System.currentTimeMillis();
        Long prev = LAST_ANOM.put(err, now);
        return prev == null || now - prev >= gapMs;
    }

    public static String errType(Throwable t) {
        if (t == null) return "NONE";
        String n = t.getClass().getSimpleName();
        String m = t.getMessage() == null ? "" : t.getMessage();
        if (m.contains("protocol") || m.contains("Protocol")) return "NET_PROTOCOL";
        if (n.contains("Decoder") || n.contains("IndexOutOfBounds")) return "NET_DECODE";
        if (n.contains("NullPointer")) return "NPE";
        return n;
    }

    public static String strip(String s) {
        if (s == null) return "";
        return s.replaceAll("§.", "");
    }

    public static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> b.append("\\\\");
                case '"' -> b.append("\\\"");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 32) b.append(' ');
                    else b.append(c);
                }
            }
        }
        return b.toString();
    }

    private static boolean allow(String lvl, String cat, String loc, String err, String msg) {
        long now = System.currentTimeMillis();
        long ws = WINDOW_START.get();
        if (now - ws > 1000L) {
            WINDOW_START.set(now);
            WINDOW_COUNT.set(0);
        }
        int n = WINDOW_COUNT.incrementAndGet();
        boolean noisy = "INFO".equals(lvl);
        if (n > GLOBAL_CAP_PER_SEC && noisy) return false;
        if (n > GLOBAL_CAP_PER_SEC * 2) return false;
        if (noisy) {
            String key = nz(cat, "") + "|" + nz(loc, "") + "|" + nz(err, "") + "|" + clip(strip(msg), 40);
            Long prev = LAST_INFO.put(key, now);
            return prev == null || now - prev >= INFO_THROTTLE_MS;
        }
        return true;
    }

    private static void ensurePaths() {
        if (gameFile != null) return;
        synchronized (LOCK) {
            if (gameFile != null) return;
            Path game = null;
            try {
                Path dir = FMLPaths.GAMEDIR.get().resolve("radaraddon").resolve("debug");
                Files.createDirectories(dir);
                game = dir.resolve("agent.jsonl");
                Path idx = dir.resolve("agent-index.txt");
                if (!Files.exists(idx)) {
                    Files.writeString(idx, indexText(), StandardCharsets.UTF_8);
                }
            } catch (Throwable ignored) {}
            gameFile = game;
            if (ANNOUNCED.compareAndSet(false, true)) {
                try {
                    com.yourname.radaraddon.RadarAddonMod.LOGGER.info(
                            "[radaraddon] agent debug file → {}",
                            gameFile == null ? "(unavailable)" : gameFile.toAbsolutePath());
                } catch (Throwable ignored) {}
            }
        }
    }

    private static String indexText() {
        return """
                radaraddon agent NDJSON (one JSON object per line)
                Files: <gamedir>/radaraddon/debug/agent.jsonl
                Console: almost never (this index + one path line at boot).
                Fields: ts,iso,side,cat,lvl,err,loc,msg,data,ex,at
                cat: vsphys | myship | bureau | blueprint | net | myship-phys
                lvl: INFO | WARN | ERROR | ANOM
                err: OK BIND_FULL DEPLOY_FAIL CHEQUE_SHORT CHEQUE_MISSING SCAN_REJECT UPLOAD_FAIL
                     PREREQ_LOCKED ARENA_BLOCK PERM COOLDOWN NOT_FOUND EXPIRED BUREAU_FULL
                     PIPE_MISSING PHYS_TPS_LOW PHYS_TPS_JUMP PHYS_STOPPED NET_PROTOCOL NET_DECODE
                     NPE UNCAUGHT OP_FAIL QUOTE_FAIL
                Rotate: 8MB → agent.jsonl.1
                """;
    }

    private static void writeRotating(Path path, String line) throws IOException {
        if (path == null) return;
        Files.createDirectories(path.getParent());
        try {
            if (Files.exists(path) && Files.size(path) > ROTATE_BYTES) {
                Path bak = path.resolveSibling(path.getFileName() + ".1");
                Files.move(path, bak, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Throwable ignored) {}
        Files.writeString(path, line, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static String side() {
        try {
            return FMLEnvironment.dist == Dist.CLIENT ? "CLIENT" : "SERVER";
        } catch (Throwable t) {
            return "UNKNOWN";
        }
    }

    private static String mergePlayer(ServerPlayer p, String dataJson) {
        String pj = playerJson(p);
        if (dataJson == null || dataJson.isBlank() || "{}".equals(dataJson)) return "{\"player\":" + pj + "}";
        if (dataJson.startsWith("{")) {
            return "{\"player\":" + pj + ",\"extra\":" + dataJson + "}";
        }
        return "{\"player\":" + pj + ",\"extra\":\"" + esc(dataJson) + "\"}";
    }

    private static void field(StringBuilder sb, String k, Object v, boolean quote) {
        if (sb.charAt(sb.length() - 1) != '{') sb.append(',');
        sb.append('"').append(k).append("\":");
        if (quote) sb.append('"').append(esc(String.valueOf(v))).append('"');
        else sb.append(v);
    }

    private static String nz(String s, String d) {
        return s == null || s.isBlank() ? d : s;
    }

    private static String clip(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String num(double v) {
        if (!Double.isFinite(v)) return "null";
        return String.format(Locale.ROOT, "%.3f", v);
    }
}
