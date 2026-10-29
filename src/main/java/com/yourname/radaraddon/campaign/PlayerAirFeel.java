package com.yourname.radaraddon.campaign;

/**
 * BAL1 (玩家 10-29：自己的导弹打战役 AI 飞机命中率偏低)：只作用于"玩家发射的导弹 → 战役 AI 飞机"的手感参数。
 * 纯逻辑（不碰 Minecraft 类型），数值来自 {@link CampaignConfig} 的 pm_* 键；pm_feel=0 时全部回到旧行为（{@link #LEGACY}）。
 * AI 打玩家、玩家对玩家、对地/对舰都不经过这里（{@link #applies}）。顶层类，无内部类型。
 */
public final class PlayerAirFeel {
    /** 近炸半径（格）：量到虚拟单位机体包围盒 / 实体战役飞机真实船体，不再量到机体中心。 */
    public static final double FUZE = 5;
    /** 虚拟战役飞机放诱饵时，玩家弹真的被骗走的概率（旧 1；BAL1 基准里虚拟路径已近 98%，默认不动，只留可调）。 */
    public static final double DECOY = 1;
    /** 实体战役 AI 飞机的热焰弹在玩家红外导引头里的视在热倍率（旧 1：TacPilot 一轮热焰骗走约八成玩家红外弹）。 */
    public static final double FLARE = .3;
    /** 虚拟战役飞机躲玩家导弹时的机动加速度倍率（旧 1；默认不动，只留可调）。 */
    public static final double EVADE = 1;
    /** 实体战役飞机的箔条骗走玩家雷达空空弹的概率倍率；同时改成每枚诱饵只掷一次（旧：1 且每 tick 重掷）。 */
    public static final double CHAFF = .25;
    public static final PlayerAirFeel LEGACY = new PlayerAirFeel(false, FUZE, 1, 1, 1, 1);
    public static final PlayerAirFeel DEFAULT = new PlayerAirFeel(true, FUZE, DECOY, FLARE, EVADE, CHAFF);

    public final boolean on;
    public final double fuze, decoy, flare, evade, chaff;

    private PlayerAirFeel(boolean on, double fuze, double decoy, double flare, double evade, double chaff) {
        this.on = on; this.fuze = fuze; this.decoy = decoy; this.flare = flare; this.evade = evade; this.chaff = chaff;
    }

    /** 由配置值构造；feel=0 → LEGACY；越界值夹回合法范围（配置写入时已校验）。 */
    public static PlayerAirFeel of(double feel, double fuze, double decoy, double flare, double evade, double chaff) {
        if (!(feel >= .5)) return LEGACY;
        return new PlayerAirFeel(true, clamp(fuze, 1, 16, FUZE), clamp(decoy, 0, 1, DECOY), clamp(flare, 0, 1, FLARE), clamp(evade, .1, 2, EVADE), clamp(chaff, 0, 1, CHAFF));
    }

    private static double clamp(double v, double lo, double hi, double fallback) {
        return Double.isFinite(v) ? Math.max(lo, Math.min(hi, v)) : fallback;
    }

    /** 战役"飞机"：会动且不是舰艇（战斗机、轰炸机、直升机）。 */
    public static boolean aircraft(CampaignKind k) {
        return k != null && k.mobile() && k != CampaignKind.SHIP;
    }

    /** 只有玩家发射的弹打战役 AI 飞机才用新参数。 */
    public static boolean applies(boolean playerRound, CampaignKind target) {
        return playerRound && aircraft(target);
    }

    /** 这次放诱饵是否骗走这发弹：按 (弹, 时刻) 确定性抽签，同一时刻重算结果不变。 */
    public boolean decoyBreaks(long seed, long clock) {
        if (!on || decoy >= 1) return true;
        if (decoy <= 0) return false;
        return unit(seed, clock) < decoy;
    }

    public double evadeScale() { return on ? evade : 1; }

    public double flareScale() { return on ? flare : 1; }

    public double chaffScale() { return on ? chaff : 1; }

    /** 玩家弹对一枚诱饵（missile, decoy 两个种子）只掷一次：同一对每 tick 得到同一结果；概率 chance × pm_chaff。 */
    public boolean chaffSeduces(long missile, long decoy, double chance) {
        return unit(missile, decoy) < chance * chaffScale();
    }

    /** [0,1) 均匀分布的确定性哈希。 */
    static double unit(long seed, long clock) {
        long x = seed * 0x9E3779B97F4A7C15L ^ clock * 0xC2B2AE3D27D4EB4FL;
        x ^= x >>> 33; x *= 0xff51afd7ed558ccdL; x ^= x >>> 33; x *= 0xc4ceb9fe1a85ec53L; x ^= x >>> 33;
        return (x >>> 11) * 0x1.0p-53;
    }
}
