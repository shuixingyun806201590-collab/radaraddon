package com.yourname.radaraddon.bench;

import java.util.Set;

/**
 * W3：目标队辐射采样。FIGHT 期间每 {@link #SAMPLE_EVERY} 拍采一次（不每拍扫索引）。
 * 一次采样 = 目标队船上非 JAMMER 辐射源条目数；&gt;0 记一次 radiating。
 * silentWindows = 相邻两次采样从"有"变"无"的次数（不是"无"的采样数）。
 * 纯类：辐射源种类按枚举名字符串传入，不 import guidance/ 或 Minecraft。
 */
public final class BenchRadiatingWindow {
    public static final int SAMPLE_EVERY = 20;

    private int samples;
    private int radiatingSamples;
    private int silentWindows;
    private boolean last;

    /** FIGHT 内第 fightTick 拍是否该采样。 */
    public static boolean due(int fightTick) {
        return fightTick > 0 && fightTick % SAMPLE_EVERY == 0;
    }

    /** 索引里一条辐射源是否计入目标队：船属于目标队且种类不是 JAMMER。 */
    public static boolean counts(long entryShipId, String kindName, Set<Long> targetShips) {
        if (kindName == null || "JAMMER".equals(kindName)) return false;
        return targetShips != null && targetShips.contains(entryShipId);
    }

    /** 记一次采样。targetEmitters = 本次 {@link #counts} 为真的条目数。 */
    public void sample(int targetEmitters) {
        boolean on = targetEmitters > 0;
        if (on) {
            radiatingSamples++;
        } else if (samples > 0 && last) {
            silentWindows++;
        }
        last = on;
        samples++;
    }

    public int samples() { return samples; }
    public int radiatingSamples() { return radiatingSamples; }
    public int silentWindows() { return silentWindows; }
}
