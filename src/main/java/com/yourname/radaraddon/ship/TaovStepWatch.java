package com.yourname.radaraddon.ship;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 物理线程写、服务器线程读：TAOV {@code AIAirForceInducer.aiAirControlLinear} 因"excessive force/torque"（合加速度或角加速度
 * > 1000）整步不施力（连抗重力也没有）的次数，按 VS 船号（MixinAIAirHoverYaw 在那两行 warn 处计数）。给王牌机动出口、
 * /radar_ai pilot 和以后的新移动逻辑判断"飞控未到位"。顶层类。
 */
public final class TaovStepWatch {

    private static final ConcurrentHashMap<Long, long[]> SKIPS = new ConcurrentHashMap<>();

    private TaovStepWatch() {}

    /** Physics thread: one step dropped on this ship. */
    public static void skipped(long shipId) {
        if (shipId <= 0L) {
            return;
        }
        if (SKIPS.size() > 1024) {
            SKIPS.clear();
        }
        long[] row = SKIPS.computeIfAbsent(shipId, k -> new long[2]);
        synchronized (row) {
            row[0]++;
            row[1] = System.currentTimeMillis();
        }
    }

    /** Steps dropped on this ship since the server started (or the table was cleared). */
    public static long count(long shipId) {
        long[] row = SKIPS.get(shipId);
        if (row == null) {
            return 0L;
        }
        synchronized (row) {
            return row[0];
        }
    }

    public static void clear() {
        SKIPS.clear();
    }
}
