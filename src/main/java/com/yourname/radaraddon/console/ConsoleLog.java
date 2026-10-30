package com.yourname.radaraddon.console;

import com.yourname.radaraddon.RadarAddonLog;
import net.minecraft.core.BlockPos;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 操作台日志：{@code [console] <核心坐标> …}，每类每台只打一次（TK-007 第 9 段）。停服清空。 */
public final class ConsoleLog {

    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();

    private ConsoleLog() {}

    public static void warnOnce(String kind, BlockPos core, String msg) {
        String key = kind + "@" + (core == null ? "-" : core.asLong());
        if (!SEEN.add(key)) return;
        RadarAddonLog.warn("[console] %s %s", core == null ? "-" : core.toShortString(), msg);
    }

    public static void reset() {
        SEEN.clear();
    }
}
