package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.RadarAddonLog;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 反导（APS/ECS）诊断日志：{@code logs/radaraddon/aps_*.log}
 * 原 /apslog 命令已在 10-25 清理中移除；默认关闭。
 */
public final class ApsDiagLog {

    private ApsDiagLog() {}

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private static volatile boolean enabled = false;
    private static Path logFile;
    private static BufferedWriter writer;
    private static final AtomicLong seq = new AtomicLong();
    private static MinecraftServer boundServer;

    /** 每 ECS 摘要节流 */
    private static final Map<Long, Long> LAST_SUMMARY_MS = new ConcurrentHashMap<>();
    private static final long SUMMARY_INTERVAL_MS = 2000L;

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean on) {
        enabled = on;
        info("CTRL", "enabled=" + on);
        if (!on) flush();
    }

    public static synchronized Path ensureOpen(MinecraftServer server) {
        if (server == null) return logFile;
        boundServer = server;
        if (!enabled) return logFile;
        if (writer != null && logFile != null) return logFile;
        try {
            Path dir = server.getServerDirectory().toPath().resolve("logs").resolve("radaraddon");
            Files.createDirectories(dir);
            logFile = dir.resolve("aps_" + LocalDateTime.now().format(FILE_TS) + ".log");
            writer = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            writeRaw("# radaraddon APS/ECS diag " + LocalDateTime.now());
            writeRaw("# categories: SCAN AUTO ENGAGE FIRE VLS GUIDE CTRL");
            writeRaw("# /apslog on|off|status|flush");
            RadarAddonLog.info("APS diag log → " + logFile.toAbsolutePath());
        } catch (IOException e) {
            RadarAddonLog.error("ApsDiagLog open failed", e);
            writer = null;
        }
        return logFile;
    }

    public static Path currentFile() {
        return logFile;
    }

    public static void info(String category, String message) {
        log(category, message, null, null);
    }

    public static void event(ServerLevel level, BlockPos ecsPos, String category, String message) {
        log(category, message, level, ecsPos);
    }

    /** 每 ECS 约 2s 写一条扫描摘要（有威胁时强制写） */
    public static boolean shouldWriteSummary(BlockPos ecsPos, boolean force) {
        if (!enabled) return false;
        if (force) return true;
        if (ecsPos == null) return true;
        long key = ecsPos.asLong();
        long now = System.currentTimeMillis();
        Long prev = LAST_SUMMARY_MS.get(key);
        if (prev != null && now - prev < SUMMARY_INTERVAL_MS) return false;
        LAST_SUMMARY_MS.put(key, now);
        return true;
    }

    public static synchronized void flush() {
        if (writer == null) return;
        try {
            writer.flush();
        } catch (IOException ignored) {}
    }

    public static String statusLine() {
        return "apslog enabled=" + enabled
                + " file=" + (logFile == null ? "-" : logFile.getFileName());
    }

    private static synchronized void log(String category, String message, ServerLevel level, BlockPos ecsPos) {
        if (!enabled) return;
        if (writer == null && boundServer != null) ensureOpen(boundServer);
        long tick = level != null ? level.getGameTime() : -1;
        String dim = level != null ? level.dimension().location().toString() : "-";
        String ecs = ecsPos != null ? ecsPos.toShortString() : "-";
        String line = String.format("%d | %s | t=%d | %s | ecs=%s | %s | %s",
                seq.incrementAndGet(), LocalDateTime.now().format(TS), tick, dim, ecs, category, message);
        if (writer == null) {
            RadarAddonLog.info("[APS/" + category + "] " + message);
            return;
        }
        writeRaw(line);
        if (message.startsWith("FAIL") || message.startsWith("CIWS kill")) {
            RadarAddonLog.info("[APS/" + category + "] ecs=" + ecs + " " + message);
        }
    }

    private static void writeRaw(String line) {
        if (writer == null) return;
        try {
            writer.write(line);
            writer.newLine();
            if (seq.get() % 32 == 0) writer.flush();
        } catch (IOException e) {
            RadarAddonLog.warn("ApsDiagLog write failed: " + e.getMessage());
        }
    }

    public static synchronized void close() {
        flush();
        if (writer != null) {
            try {
                writer.close();
            } catch (IOException ignored) {}
        }
        writer = null;
        LAST_SUMMARY_MS.clear();
    }
}
