package com.yourname.radaraddon.debug;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Debug-session NDJSON for the FOX3 / Krunch AV. Off by default: skip-bake 热路径写盘会涨文件并卡物理线程。
 */
public final class SessionCrashProbe {

    public static final boolean ON = false;
    public static final String RUN = "voxel-claim";
    private static final String SESSION = "a1aecd";
    private static final Path FILE = Path.of("D:/5/debug-a1aecd.log");
    private static final Object LOCK = new Object();
    private static final ConcurrentHashMap<String, AtomicInteger> COUNTS = new ConcurrentHashMap<>();

    private SessionCrashProbe() {}

    public static void emit(String hyp, String loc, String msg, String dataJson) {
        if (!ON) {
            return;
        }
        try {
            String line = "{\"sessionId\":\"" + SESSION + "\",\"runId\":\"" + RUN + "\",\"hypothesisId\":\""
                    + esc(hyp) + "\",\"location\":\"" + esc(loc) + "\",\"message\":\"" + esc(msg)
                    + "\",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":"
                    + (dataJson == null || dataJson.isBlank() ? "{}" : dataJson) + "}\n";
            synchronized (LOCK) {
                Files.writeString(FILE, line, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void emitThrottled(String key, int keep, int every, String hyp, String loc, String msg, String dataJson) {
        if (!ON) {
            return;
        }
        int n = COUNTS.computeIfAbsent(key, k -> new AtomicInteger()).incrementAndGet();
        if (n > keep && (every <= 0 || (n % every) != 0)) {
            return;
        }
        emit(hyp, loc, msg, dataJson);
    }

    public static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
