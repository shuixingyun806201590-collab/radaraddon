package com.yourname.radaraddon;

import com.yourname.radaraddon.debug.AgentDebugLog;
import org.slf4j.Logger;

/**
 * 统一的日志工具类，封装 RadarAddonMod.LOGGER。
 * 支持 DEBUG 开关（默认关闭，可通过命令/配置开启）。
 * VS2、网络等关键路径日志应使用此类，便于统一管理和调试。
 */
public class RadarAddonLog {

    private static final Logger LOGGER = RadarAddonMod.LOGGER;

    /** 是否输出 DEBUG 级别日志（默认 false，可通过 /radaraddon debug 命令切换） */
    public static boolean DEBUG = false;

    // ==================== INFO ====================
    public static void info(String msg) {
        LOGGER.info("[RadarAddon] {}", msg);
    }

    public static void info(String format, Object... args) {
        LOGGER.info("[RadarAddon] " + String.format(format, args));
    }

    // ==================== DEBUG ====================
    public static void debug(String msg) {
        if (DEBUG) {
            LOGGER.debug("[RadarAddon DEBUG] {}", msg);
            mirror("DEBUG", msg, null);
        }
    }

    public static void debug(String format, Object... args) {
        if (DEBUG) {
            String msg = String.format(format, args);
            LOGGER.debug("[RadarAddon DEBUG] " + msg);
            mirror("DEBUG", msg, null);
        }
    }

    // ==================== WARN ====================
    public static void warn(String msg) {
        LOGGER.warn("[RadarAddon WARN] {}", msg);
        mirror("WARN", msg, null);
    }

    public static void warn(String format, Object... args) {
        String msg = String.format(format, args);
        LOGGER.warn("[RadarAddon WARN] " + msg);
        mirror("WARN", msg, null);
    }

    public static void warn(String msg, Throwable t) {
        LOGGER.warn("[RadarAddon WARN] " + msg, t);
        mirror("WARN", msg, t);
    }

    // ==================== ERROR ====================
    public static void error(String msg) {
        LOGGER.error("[RadarAddon ERROR] {}", msg);
        mirror("ERROR", msg, null);
    }

    public static void error(String format, Object... args) {
        String msg = String.format(format, args);
        LOGGER.error("[RadarAddon ERROR] " + msg);
        mirror("ERROR", msg, null);
    }

    public static void error(String msg, Throwable t) {
        LOGGER.error("[RadarAddon ERROR] " + msg, t);
        mirror("ERROR", msg, t);
    }

    private static void mirror(String lvl, String msg, Throwable t) {
        try {
            if ("DEBUG".equals(lvl)) {
                AgentDebugLog.info("log", "RadarAddonLog", msg, null);
            } else if ("ERROR".equals(lvl)) {
                AgentDebugLog.error("log", "RadarAddonLog", "LOG", msg, t, null);
            } else {
                AgentDebugLog.warn("log", "RadarAddonLog", "LOG", msg, null);
            }
        } catch (Throwable ignored) {}
    }

    // ==================== 辅助 ====================

    /** 设置 DEBUG 开关 */
    public static void setDebug(boolean enabled) {
        DEBUG = enabled;
        info("DEBUG mode " + (enabled ? "enabled" : "disabled"));
    }
}
