package com.yourname.radaraddon.campaign;

import java.util.Set;

/**
 * STRIKE-2（用户 11-09“轰炸的时候城区防空需要开启 但是他们命中率会降低 更多是作为氛围组”）：
 * 有玩家正在执行轰炸合同的城镇，城防炮开火作氛围——不论是不是首都/主城、有没有攻城、有没有被惹；
 * 但每发的会合点随机偏开 {@link #SPREAD_MIN}–{@link #SPREAD_MAX} 格（只有 {@link #ACCURATE_CHANCE} 的弹按原解算打），
 * 炸点在飞机周围一片，偶尔近炸。正在被围攻的城不进氛围模式（攻城照原精度）。
 * 目标城镇集合由 StrikeOps 每秒刷新；停服/卸载清空。纯 Java 部分（{@link #scatter}）离线可测。
 */
public final class CampaignStrikeFlak {

    /** 会合点偏移距离（格）。近炸引信半径远小于下限，所以偏开的弹基本只在附近炸开。 */
    public static final double SPREAD_MIN = 18, SPREAD_MAX = 45;
    /** 每发按原解算打的机会（命中率降低，不为零）。 */
    public static final double ACCURATE_CHANCE = 0.04;

    private static volatile Set<Integer> towns = Set.of();

    private CampaignStrikeFlak() {}

    /** StrikeOps 每秒：有进行中轰炸合同的城位。 */
    public static void setTowns(Set<Integer> slots) {
        towns = slots == null || slots.isEmpty() ? Set.of() : Set.copyOf(slots);
    }

    public static boolean target(int slot) {
        return towns.contains(slot);
    }

    public static boolean any() {
        return !towns.isEmpty();
    }

    public static void clear() {
        towns = Set.of();
    }

    /**
     * 用户 11-10“轰炸时城区防空如果目标在 400m 高度以下才会回归正常精准度 晚上则会来到 300m 才回归正常精度”：
     * 目标离城镇地面（铺装层 ey）低于此高度（格≈米），氛围城也按原解算打；白天 400、夜里 300。
     */
    public static final double TRUE_BELOW_DAY = 400, TRUE_BELOW_NIGHT = 300;

    /** 这一发要不要偏开：只在氛围城，且目标不低于（白天/夜里的）门槛高度时。 */
    public static boolean scatterAt(double heightAboveTown, boolean night) {
        return heightAboveTown >= (night ? TRUE_BELOW_NIGHT : TRUE_BELOW_DAY);
    }

    public static final int OFF = 0, TRUE_AIM = 1, MOOD = 2;

    /**
     * 一座城这一秒怎么开火（CampaignCityFlak.refresh 用）。
     * @param sieges       city_siege 开着
     * @param why          原有规则不开火的原因（null = 原规则会开火：首都、被围攻或被惹的主城）
     * @param strikeTarget 有玩家正在对它执行轰炸合同
     * @return OFF / TRUE_AIM（原精度）/ MOOD（轰炸氛围：偏开瞄准）
     */
    public static int mode(boolean sieges, String why, boolean strikeTarget, boolean taken, boolean besieged, boolean hasGuns, boolean playerNear) {
        if (strikeTarget && !taken && !besieged && hasGuns && playerNear) return MOOD;   // 轰炸期间即使被炸“惹了”也不变准
        return sieges && why == null ? TRUE_AIM : OFF;
    }

    /**
     * 氛围射击：把解算 {dx, dy, dz, t, ...}（会合点相对炮口）的会合点随机偏开；返回新数组，不改入参。
     * @param pick   [0,1)：小于 ACCURATE_CHANCE 时原样返回（这一发是准的）
     * @param dist   [0,1)：偏移距离在 SPREAD_MIN..SPREAD_MAX 里的位置
     * @param azim   [0,1)：水平方位
     * @param elev   [0,1)：竖直分量，偏向水平和上方（-0.35..0.75），不往地上压
     */
    public static double[] scatter(double[] sol, double pick, double dist, double azim, double elev) {
        double[] out = sol.clone();
        if (pick < ACCURATE_CHANCE) return out;
        double r = SPREAD_MIN + (SPREAD_MAX - SPREAD_MIN) * clamp01(dist);
        double a = 2 * Math.PI * clamp01(azim);
        double up = -0.35 + 1.10 * clamp01(elev);
        double flat = Math.sqrt(Math.max(0, 1 - up * up));
        out[0] += r * flat * Math.cos(a);
        out[1] += r * up;
        out[2] += r * flat * Math.sin(a);
        return out;
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v >= 1 ? Math.nextDown(1.0) : v);
    }
}
