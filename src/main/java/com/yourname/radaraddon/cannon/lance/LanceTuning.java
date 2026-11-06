package com.yourname.radaraddon.cannon.lance;

/**
 * LANCE-1 数值（第一版，供用户再调；改这里，卡 docs/ai/tasks/2026-11-06-lance1-light-lance.md 第 3 段同表）。
 * 纯 Java，无 MC 依赖，tools/ai/test_light_lance*.py 直接 javac。
 * <p>
 * 锚点：CBC 穿甲机关炮弹 14 伤害/发，默认 50 发/分 ≈ 12 HP/s；CBC 方块耐久 = 10×韧性（石头一类约 60 点量级）。
 * 红≈半门机关炮，黄≈一门，白≈两门，淡蓝≈四门；方块破坏同序递增。
 */
public final class LanceTuning {
    private LanceTuning() {}

    public static final int TPS = 20;

    // ---- 时序 ----
    /** 前摇（充能）3.5 s，与美术 laser_charge_ready 3.5 s 同步。 */
    public static final int CHARGE_TICKS = 70;
    /** 默认 1 节散热时每个颜色阶段的时长：红 0–4 s、黄 4–8 s、白 8–12 s、12 s 起淡蓝过载。 */
    public static final int STAGE_TICKS = 80;
    /** 每多一节散热，红/黄/白阶段与“到过载”的时间同比例拉长 50%。 */
    public static final double STRETCH_PER_RADIATOR = 0.5;
    /** 拉长只计前 16 节（防无限长炮永不过载）；CBC 自身炮长上限另有配置。 */
    public static final int MAX_STRETCH_RADIATORS = 16;
    /** 淡蓝过载：不能停火，5 s 后自爆。不随散热节拉长。 */
    public static final int OVERLOAD_TICKS = 100;
    /** 充能中断电超过 1 s 则放弃充能（已耗电不退）。 */
    public static final int NO_POWER_ABORT_TICKS = 20;
    /** fireShot（AI/TAOV 等 tryFiringShot）当作“按住扳机”这么久。 */
    public static final int PULSE_HOLD_TICKS = 10;

    // ---- 冷却：冷却时长 = max(2 s, 已开火 tick × 阶段系数) ----
    public static final int MIN_COOL_TICKS = 40;
    /** 下标 = LanceStage.index；淡蓝不会正常停火（只会自爆），留 1.0 作兜底。 */
    public static final double[] COOL_PER_FIRE_TICK = {0.0, 0.5, 0.75, 1.0, 1.0};

    // ---- 能量（FE） ----
    /** 用户 11-06 拍板：出束约 10 000 FE/s = 500 FE/tick，各阶段同速（过载照常耗、但断电不停）。 */
    public static final long FIRE_FE_PER_TICK_USER = 500L;
    /** 前摇与出束同速：500 FE/tick × 70 tick = 35 000 FE。 */
    public static final long CHARGE_FE = FIRE_FE_PER_TICK_USER * 70;
    /** 开火每 tick 耗电，下标 = 阶段。 */
    public static final long[] FIRE_FE_PER_TICK = {0L, FIRE_FE_PER_TICK_USER, FIRE_FE_PER_TICK_USER, FIRE_FE_PER_TICK_USER, FIRE_FE_PER_TICK_USER};
    /** 光矛按炮座记的 FE 缓存（不存档、不对外暴露）与单 tick 最大拉电：50 万 = 一次前摇 + 约 46 s 出束；单 tick 收 5 万 ≫ 500。 */
    public static final int BUFFER_FE = 500_000;
    public static final int MAX_RECEIVE_FE = 50_000;

    // ---- 伤害（晴天值，再乘天气系数） ----
    /** 用户 11-06："光矛的伤害过于低"，拍板全部 ×5（原 6/12/24/48、15/35/80/200）。 */
    public static final double DAMAGE_SCALE_USER = 5.0;
    /**
     * 方块另加：用户 11-06 用 ×5 的包实测红光要 7 s 才烧穿一层 railways:white_flat_riveted_locometal（游戏里的主装甲），
     * 要求红光 1.5 s 烧穿一层；按实测线性再 ×7/1.5，各阶段同比例（红 350 / 黄 817 / 白 1867 / 淡蓝 4667 每秒）。
     */
    public static final double BLOCK_SCALE_USER = DAMAGE_SCALE_USER * 7.0 / 1.5;
    /** 实体 HP/s，下标 = 阶段。每 10 tick 结一次（半秒的量）。 */
    public static final double[] ENTITY_DPS = {0.0, 6.0 * DAMAGE_SCALE_USER, 12.0 * DAMAGE_SCALE_USER, 24.0 * DAMAGE_SCALE_USER, 48.0 * DAMAGE_SCALE_USER};
    /** 落点方块 CBC 破坏剂量/秒（=CBC 损伤点，满 10×韧性 碎块），每 5 tick 结一次。 */
    public static final double[] BLOCK_DPS = {0.0, 15.0 * BLOCK_SCALE_USER, 35.0 * BLOCK_SCALE_USER, 80.0 * BLOCK_SCALE_USER, 200.0 * BLOCK_SCALE_USER};
    /** 白：落点四邻（垂直光束的十字）按此比例；淡蓝：3×3 一圈八邻。 */
    public static final double[] SPLASH_FACTOR = {0.0, 0.0, 0.0, 0.4, 0.6};
    /** 白/淡蓝点燃实体秒数。 */
    public static final int[] IGNITE_SECONDS = {0, 0, 0, 3, 6};
    public static final int ENTITY_PERIOD = 10;
    /** 11-06 moving targets (user: "比之前好的多" but still weak): every tick, so the burn spot (LanceBurn) follows a fast hull one block at a time
     *  instead of jumping 2-4 blocks between hits; the dose per second is unchanged (BLOCK_DPS x period / TPS). */
    public static final int BLOCK_PERIOD = 1;
    /** 实体判定半宽（格），与美术光柱 0.6 宽同量级。 */
    public static final double HIT_HALF_WIDTH = 0.4;

    // ---- 距离 ----
    /** 光束射程上限（格），超出已加载区块再截短。 */
    public static final double MAX_RANGE = 384.0;
    /** 服务端把光束广播给离光束线段水平距离这么近的玩家（不看目标区块是否加载）。 */
    public static final double BROADCAST_RADIUS = 512.0;

    // ---- 自爆 ----
    public static final double EXPLOSION_POWER_BASE = 10.0;
    public static final double EXPLOSION_POWER_PER_RADIATOR = 0.5;
    public static final double EXPLOSION_POWER_MAX = 16.0;

    /** 散热节拉长系数 k(R) = 1 + 0.5 (R-1)，R 夹在 [1,16]。 */
    public static double stretch(int radiators) {
        int r = Math.max(1, Math.min(MAX_STRETCH_RADIATORS, radiators));
        return 1.0 + STRETCH_PER_RADIATOR * (r - 1);
    }

    /** 阶段起点（开火 tick），stage 取 RED..BLUE 下标 1..4。 */
    public static int stageStart(int stage, int radiators) {
        if (stage <= 1) return 0;
        int s = Math.min(stage, 4) - 1;
        return (int) Math.round(STAGE_TICKS * s * stretch(radiators));
    }

    /** 已开火 fireTicks 时的阶段下标（1..4）。 */
    public static int stageAt(int fireTicks, int radiators) {
        for (int s = 4; s >= 2; s--) {
            if (fireTicks >= stageStart(s, radiators)) return s;
        }
        return 1;
    }

    /** 到过载（淡蓝）的开火 tick。 */
    public static int overloadStart(int radiators) {
        return stageStart(4, radiators);
    }

    public static int coolTicks(int fireTicks, int stage) {
        int s = Math.max(0, Math.min(COOL_PER_FIRE_TICK.length - 1, stage));
        return Math.max(MIN_COOL_TICKS, (int) Math.ceil(Math.max(0, fireTicks) * COOL_PER_FIRE_TICK[s]));
    }

    public static long chargeFePerTick() {
        return (CHARGE_FE + CHARGE_TICKS - 1) / CHARGE_TICKS;
    }

    public static long fireFePerTick(int stage) {
        return FIRE_FE_PER_TICK[Math.max(0, Math.min(FIRE_FE_PER_TICK.length - 1, stage))];
    }

    public static double entityDamagePerHit(int stage, double weather) {
        int s = Math.max(0, Math.min(4, stage));
        return ENTITY_DPS[s] * ENTITY_PERIOD / TPS * weather;
    }

    public static double blockDosePerHit(int stage, double weather) {
        int s = Math.max(0, Math.min(4, stage));
        return BLOCK_DPS[s] * BLOCK_PERIOD / TPS * weather;
    }

    public static double explosionPower(int radiators) {
        return Math.min(EXPLOSION_POWER_MAX, EXPLOSION_POWER_BASE + EXPLOSION_POWER_PER_RADIATOR * Math.max(0, radiators));
    }
}
