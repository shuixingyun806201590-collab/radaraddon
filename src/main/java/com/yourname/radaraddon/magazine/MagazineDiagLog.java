package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonLog;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 弹药库诊断日志：写入游戏目录 {@code logs/radaraddon/magazine_*.log}。
 * <p>
 * 原 /maglog 命令已在 10-25 清理中移除；默认关闭。
 */
public final class MagazineDiagLog {

    private MagazineDiagLog() {}

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** Off since the 10-25 cleanup (no /maglog any more): normal play writes no logs/radaraddon/magazine_*.log. */
    private static volatile boolean enabled = false;
    /** 关键类别同步刷到操作者聊天（HURT / COOKOFF / CBC / SNAP / FAIL） */
    private static volatile boolean chatWatch = false;
    private static volatile UUID watchPlayer;

    private static Path logFile;
    private static BufferedWriter writer;
    private static final AtomicLong seq = new AtomicLong();
    private static MinecraftServer boundServer;

    public static boolean isEnabled() {
        return enabled;
    }

    public static boolean isChatWatch() {
        return chatWatch;
    }

    public static synchronized void setEnabled(boolean on) {
        enabled = on;
        info("CTRL", "enabled=" + on);
        if (!on) flush();
    }

    public static synchronized void setChatWatch(boolean on, ServerPlayer player) {
        chatWatch = on;
        watchPlayer = on && player != null ? player.getUUID() : null;
        info("CTRL", "watch=" + on + (player != null ? " player=" + player.getGameProfile().getName() : ""));
        flush();
    }

    public static synchronized Path ensureOpen(MinecraftServer server) {
        if (server == null) return logFile;
        boundServer = server;
        if (!enabled) return logFile;
        if (writer != null && logFile != null) return logFile;
        try {
            Path dir = server.getServerDirectory().toPath().resolve("logs").resolve("radaraddon");
            Files.createDirectories(dir);
            logFile = dir.resolve("magazine_" + LocalDateTime.now().format(FILE_TS) + ".log");
            writer = Files.newBufferedWriter(logFile, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            writeRaw("# radaraddon magazine diag session " + LocalDateTime.now());
            writeRaw("# columns: seq | wall | gameTick | dim | category | message");
            RadarAddonLog.info("Magazine diag log → " + logFile.toAbsolutePath());
        } catch (IOException e) {
            RadarAddonLog.error("MagazineDiagLog open failed", e);
            writer = null;
        }
        return logFile;
    }

    public static Path currentFile() {
        return logFile;
    }

    public static void banner(String title) {
        log("INFO", "BANNER", "======== " + title + " ========", null);
    }

    public static void info(String category, String message) {
        log("INFO", category, message, null);
    }

    public static void ok(String category, String message) {
        log("OK", category, message, null);
    }

    public static void fail(String category, String message) {
        log("FAIL", category, message, null);
    }

    public static void anomaly(String category, String message) {
        log("ANOMALY", category, message, null);
        RadarAddonLog.warn("[MagDiag ANOMALY][" + category + "] " + message);
    }

    public static void event(ServerLevel level, String category, String message) {
        log("INFO", category, message, level);
    }

    private static synchronized void log(String levelTag, String category, String message, ServerLevel level) {
        if (!enabled) return;
        if (writer == null && boundServer != null) ensureOpen(boundServer);
        if (writer == null) return;
        long n = seq.incrementAndGet();
        String wall = LocalDateTime.now().format(TS);
        String tick = level != null ? Long.toString(level.getGameTime()) : "-";
        String dim = level != null ? level.dimension().location().toString() : "-";
        writeRaw(n + " | " + wall + " | " + tick + " | " + dim + " | " + levelTag + "/" + category + " | " + message);
        if ((n & 15L) == 0L) flush();
        maybeChat(levelTag, category, message);
    }

    private static void maybeChat(String levelTag, String category, String message) {
        if (!chatWatch || boundServer == null || watchPlayer == null) return;
        if (!shouldEcho(category)) return;
        ServerPlayer p = boundServer.getPlayerList().getPlayer(watchPlayer);
        if (p == null) return;
        String shortMsg = message.length() > 160 ? message.substring(0, 157) + "..." : message;
        p.sendSystemMessage(Component.literal(
                "[maglog " + levelTag + "/" + category + "] " + shortMsg));
    }

    private static boolean shouldEcho(String category) {
        return switch (category) {
            case "HURT", "COOKOFF", "SNAP", "CBC", "FAIL", "ANOMALY", "BANNER", "MARK", "CMD" -> true;
            default -> false;
        };
    }

    private static void writeRaw(String line) {
        if (writer == null) return;
        try {
            writer.write(line);
            writer.newLine();
        } catch (IOException e) {
            RadarAddonLog.warn("MagazineDiagLog write failed: " + e.getMessage());
        }
    }

    public static synchronized void flush() {
        if (writer == null) return;
        try {
            writer.flush();
        } catch (IOException ignored) {}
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

    public static String statusLine() {
        return "maglog enabled=" + enabled
                + " watch=" + chatWatch
                + " file=" + (logFile != null ? logFile.toAbsolutePath() : "(none)")
                + " seq=" + seq.get();
    }
}
