package com.yourname.radaraddon;

import com.yourname.radaraddon.debug.AgentDebugLog;

import java.util.concurrent.ConcurrentHashMap;

/** 机载雷达专服诊断。同一种情况五秒一条，写进游戏日志。 */
public final class AirborneRadarTrace {

    private static final ConcurrentHashMap<String, Long> LAST = new ConcurrentHashMap<>();

    private AirborneRadarTrace() {}

    public static void line(String key, String msg) {
        if (key == null || msg == null) return;
        long now = System.currentTimeMillis();
        Long prev = LAST.get(key);
        if (prev != null && now - prev < 5000L) return;
        LAST.put(key, now);
        RadarAddonMod.LOGGER.info("[AirborneRadar] {}", msg);
        try {
            AgentDebugLog.info(AgentDebugLog.CAT_NET, "airborne", msg, "{}");
        } catch (Throwable ignored) {
        }
    }
}
