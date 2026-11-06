package com.yourname.radaraddon.cannon.lance;

/**
 * LANCE-2 散热白烟节奏（美术 thermal_fx.json / README）：面包 whitetrailsmoke_1 原帧，每节散热顶部两个排气口交替；
 * 出束中每节每 0.25 s 一片（节间错开），冷却中热量 >0.15 时每 0.5 s 一片；停火后 +0.1 s 与 +0.2 s 两股更大的上冲烟团。
 * 烟片寿命 2.3 s，宽 1.2–2.8 格（停火团 1.65–3.25），世界 +Y 上升 0.85–1.54 格/秒；每门同时 ≤40 片、全局 ≤96 片。
 * 纯 Java。
 */
public final class LanceSmokeMath {
    public static final int LIFE_TICKS = 46;
    public static final int SPACING_FIRING = 5;
    public static final int SPACING_COOLING = 10;
    public static final double COOLING_MIN_HEAT = 0.15;
    public static final int[] BURST_TICKS = {2, 4};
    /** 面包烟片默认半宽 0.1–0.2 ×35 → 宽 7–14 格；乘此系数得美术宽度。 */
    public static final double NORMAL_SCALE = 0.2;
    public static final double BURST_SCALE = 0.233;
    public static final double BASE_WIDTH_MIN = 7.0;
    public static final double BASE_WIDTH_MAX = 14.0;
    public static final double RISE_MIN = 0.85 / 20.0;
    public static final double RISE_MAX = 1.54 / 20.0;
    /** 面包烟片 gravity 0.2 → 每 tick yd −0.008；每 tick 重设速度时补回，烟匀速上浮。 */
    public static final double GRAVITY_COMP = 0.04 * 0.2;
    public static final int PER_LANCE = 40;
    public static final int GLOBAL = 96;
    public static final int MAX_MODULES = 16;

    private LanceSmokeMath() {}

    /** 第 module 节在该阶段第 tickInPhase tick 是否出一片常规烟。 */
    public static boolean emits(LancePhase phase, double heat, long tickInPhase, int module) {
        if (module < 0 || module >= MAX_MODULES || tickInPhase < 0) return false;
        if (phase.beam()) return Math.floorMod(tickInPhase + module, SPACING_FIRING) == 0;
        if (phase == LancePhase.COOLING) {
            return heat > COOLING_MIN_HEAT && Math.floorMod(tickInPhase + module, SPACING_COOLING) == 0;
        }
        return false;
    }

    /** 停火后的两股上冲。 */
    public static boolean burst(LancePhase phase, long sinceStop) {
        if (phase != LancePhase.COOLING) return false;
        for (int t : BURST_TICKS) if (sinceStop == t) return true;
        return false;
    }

    /** 两个排气口交替。 */
    public static boolean leftVent(long serial) {
        return (serial & 1L) == 0L;
    }

    public static double rise(double rand01) {
        return RISE_MIN + (RISE_MAX - RISE_MIN) * Math.max(0, Math.min(1, rand01));
    }
}
