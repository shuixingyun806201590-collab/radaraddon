package com.yourname.radaraddon.roulette;

/** ROULETTE-1「磷光轮盘」可调数值（默认值待用户拍板，见 docs/ai/tasks/2026-11-10-roulette1-milu-roulette.md）。 */
public final class RouletteConfig {

    private RouletteConfig() {}

    /** 可选下注（券）。 */
    public static final int[] BETS = {100, 500, 2000};
    /** 赢了返还下注 × 此倍数（2.0 = 净赚 1 倍）。 */
    public static final double WIN_MULT = 2.0;
    /** 双方信号（血量）。 */
    public static final int HP = 3;
    /** 每次装弹的弹数范围（至少 1 实 1 空）。 */
    public static final int MIN_SHELLS = 2, MAX_SHELLS = 6;
    /** 每次装弹双方各补几个道具；持有上限。 */
    public static final int ITEMS_PER_LOAD = 2, MAX_ITEMS = 6;
    /** 米露每一步的间隔（tick）。 */
    public static final int DEALER_STEP_TICKS = 24;
    /** 一局最多多少步（防死循环；到了按信号多者胜，相同庄家胜）。 */
    public static final int MAX_STEPS = 400;
    /** 开局要在呼叫电台多少格内。 */
    public static final double HALL_RANGE = 16.0;
}
