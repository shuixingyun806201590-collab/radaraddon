package com.yourname.radaraddon.company.strike;

/**
 * STRIKE-1 轰炸合同的全部可调数值（默认值待用户拍板，见 docs/ai/tasks/2026-11-09-strike1-bomb-contract.md §3.6）。
 * 纯常量类：不引 Minecraft 类型，离线测试直接读。
 */
public final class StrikeConfig {

    private StrikeConfig() {}

    /** 合同时长：2 小时，按主世界游戏时间（停服不计时）。 */
    public static final long DURATION_TICKS = 2L * 60L * 60L * 20L;
    /** 需求当量：8 颗 32 威力。 */
    public static final double REQUIRED_YIELD = 256.0;
    /** 当量容差：投到 REQUIRED − TOL 就触发结算。 */
    public static final double YIELD_TOLERANCE = 32.0;
    /** 达量后再等多久收齐同一串炸弹（tick）。 */
    public static final long SETTLE_GRACE_TICKS = 200L;
    /** 距框心多远的爆炸算“这次轰炸”（格，水平距离）。 */
    public static final double RECORD_RADIUS = 192.0;
    /** 框外此距离内算半命中（格）。 */
    public static final double NEAR_BAND = 6.0;
    /** 框半边长（格）：边长 40–64。 */
    public static final int BOX_HALF_MIN = 20;
    public static final int BOX_HALF_MAX = 32;
    /** 框必须完全落在城心此比例半径的圆盘内。 */
    public static final double BOX_IN_CITY = 0.85;

    /** 基础奖金（券，= A 档满当量；用户 11-09“收益大概是 3000 券左右”）与档位倍率。 */
    public static final int BONUS = 3000;
    public static final double MULT_S = 1.5;
    public static final double MULT_A = 1.0;
    public static final double MULT_B = 0.5;
    /** 精度档位门槛。 */
    public static final double GRADE_S = 0.85;
    public static final double GRADE_A = 0.70;
    /** 框内当量占比低于此值即判偏离（仅扣声望）。 */
    public static final double FAIL_HIT_RATIO = 0.5;
    /** 精度 = W_HIT·命中比 + (1−W_HIT)·CEP 分。 */
    public static final double W_HIT = 0.7;
    /** 兼容旧版罚款常量，不再扣券。 */
    public static final int PENALTY_FAIL = 0;
    public static final int PENALTY_TIMEOUT = 0;
    /** 声望增减。 */
    public static final int REP_S = 4;
    public static final int REP_A = 3;
    public static final int REP_B = 2;
    public static final int REP_FAIL = -1;
    public static final int REP_TIMEOUT = -1;

    /**
     * 轰炸奖金是否受个人日封顶（MarketConfig.dailyProfitCap 最高 180 券，放不下一单 3000）。默认 false：不受封顶、也不占封顶额度；
     * 用户 11-09“不用防刷”：不设每日单数上限，只靠 {@link #MAX_ACTIVE}（同时 1 单）+ 2 小时时限 + 真投够当量来自然限速。
     */
    public static final boolean OBEY_DAILY_CAP = false;
    /**
     * CALL-1（用户 11-09 公司废案，单人接单）：默认只算接单人本人投的弹；true 时同一合同档的其他人也算
     * （个人档只有本人，所以 true 只对迁移前遗留的旧数据有区别）。
     */
    public static final boolean COUNT_COMPANY_MEMBERS = false;
    /**
     * 认不出投弹人（挂架/弹舱弹没有 owner、发射船也对不上人）时，爆点水平距离此值内的接单人算投弹人
     * （用户 11-09“投掷了炸弹 进度怎么没有涨”）。
     */
    public static final double FALLBACK_REACH = 512.0;   // 用户 11-09“改成水平512吧”（原 256）
    /** 只算炸弹类（导弹/炮弹不算）。 */
    public static final boolean BOMBS_ONLY = true;
    /** 每日轰炸单数 / 同时进行数。 */
    public static final int STRIKE_OFFERS = 2;
    public static final int MAX_ACTIVE = 1;
    /** 命中表最多存几条（之后只累计总量）。 */
    public static final int MAX_HITS = 256;

    /** 照片边长（像素 = 格）。 */
    public static final int PHOTO_PX = 160;
    /** 编码后照片字节上限。 */
    public static final int PHOTO_MAX_BYTES = 16 * 1024;
    /** 每 tick 最多采几个已加载区块。 */
    public static final int PHOTO_CHUNKS_PER_TICK = 8;
    /** 工作线程最多等城市重规划多久（毫秒），超时则不画房屋。 */
    public static final long PHOTO_PLAN_WAIT_MS = 8_000L;
}
