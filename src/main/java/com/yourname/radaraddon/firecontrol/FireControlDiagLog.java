package com.yourname.radaraddon.firecontrol;

import com.yourname.radaraddon.RadarAddonLog;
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
import java.util.concurrent.atomic.AtomicLong;

/**
 * 火控诊断日志：{@code logs/radaraddon/firecontrol_*.log}
 * 命令：{@code /fclog on|off|status|flush}
 */
public final class FireControlDiagLog {

    private FireControlDiagLog() {}

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** 默认关：FLY 每 10 tick 打 latest.log 会在交火时拖死专用服。需要时 {@code /fclog on}。 */
    private static volatile boolean enabled = false;
    private static Path logFile;
    private static BufferedWriter writer;
    private static final AtomicLong seq = new AtomicLong();
    private static MinecraftServer boundServer;

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean on) {
        enabled = on;
        if (on && boundServer != null) ensureOpen(boundServer);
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
            logFile = dir.resolve("firecontrol_" + LocalDateTime.now().format(FILE_TS) + ".log");
            writer = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            writeRaw("# radaraddon firecontrol diag " + LocalDateTime.now());
            writeRaw("# /fclog on|off|status|flush — shell SPAWN/FLY/IMPACT + PROBE/SOLVE");
            RadarAddonLog.info("Firecontrol diag log → " + logFile.toAbsolutePath());
        } catch (IOException e) {
            RadarAddonLog.error("FireControlDiagLog open failed", e);
            writer = null;
        }
        return logFile;
    }

    public static Path currentFile() {
        return logFile;
    }

    public static void info(String category, String message) {
        log(category, message, null);
    }

    public static void event(ServerLevel level, String category, String message) {
        log(category, message, level);
    }

    public static synchronized void flush() {
        if (writer == null) return;
        try {
            writer.flush();
        } catch (IOException ignored) {}
    }

    public static String statusLine() {
        return "fclog enabled=" + enabled
                + " file=" + (logFile == null ? "-" : logFile.getFileName());
    }

    private static synchronized void log(String category, String message, ServerLevel level) {
        if (!enabled) return;
        if (writer == null && boundServer != null) ensureOpen(boundServer);
        if (writer == null) {
            if (mirrorToLatestLog(category)) {
                RadarAddonLog.info("[FC/" + category + "] " + message);
            }
            if (isShellCat(category)) {
                mirrorShell(category, message);
            }
            return;
        }
        long tick = level != null ? level.getGameTime() : -1;
        String dim = level != null ? level.dimension().location().toString() : "-";
        String line = String.format("%d | %s | t=%d | %s | %s | %s",
                seq.incrementAndGet(), LocalDateTime.now().format(TS), tick, dim, category, message);
        writeRaw(line);
        if (mirrorToLatestLog(category)) {
            RadarAddonLog.info("[FC/" + category + "] " + message);
        }
        if (isShellCat(category)) {
            mirrorShell(category, message);
        }
    }

    private static boolean isShellCat(String category) {
        return "SPAWN".equals(category) || "SPLASH".equals(category)
                || "IMPACT".equals(category) || "EXPIRE".equals(category)
                || "UNLOADED".equals(category);
    }

    /** FLY/PROBE 每几 tick 一条，不要进 latest.log。 */
    private static boolean mirrorToLatestLog(String category) {
        return !"FLY".equals(category) && !"PROBE".equals(category);
    }

    /** 炮弹起落点另写游戏目录 {@code logs/radaraddon/shelltrace.jsonl}。 */
    public static void mirrorShell(String category, String message) {
        try {
            Path dir;
            if (boundServer != null) {
                dir = boundServer.getServerDirectory().toPath().resolve("logs").resolve("radaraddon");
            } else {
                dir = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().resolve("logs").resolve("radaraddon");
            }
            Files.createDirectories(dir);
            Path file = dir.resolve("shelltrace.jsonl");
            String safe = message == null ? "" : message.replace('\\', '/').replace('"', '\'');
            String line = "{\"ts\":" + System.currentTimeMillis()
                    + ",\"cat\":\"" + category
                    + "\",\"msg\":\"" + safe + "\"}";
            Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
    }

    private static void writeRaw(String line) {
        if (writer == null) return;
        try {
            writer.write(line);
            writer.newLine();
            if (seq.get() % 64 == 0) writer.flush();
        } catch (IOException e) {
            RadarAddonLog.warn("FireControlDiagLog write failed: " + e.getMessage());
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
    }
}
