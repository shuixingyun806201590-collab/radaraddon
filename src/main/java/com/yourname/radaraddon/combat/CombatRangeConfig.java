package com.yourname.radaraddon.combat;

/**
 * BVR 交战距离表（格≈米）。泡泡加载另议；本类只管探测/锁定/包线数字。
 */
public final class CombatRangeConfig {
    private CombatRangeConfig() {}

    /** 搜索理论上限（约 60 块口径） */
    public static final int SEARCH_MAX = 9000;
    /** 搜索近盲区：近于此不报目标（格≈米）。过大时港内邻舰会被吃掉。 */
    public static final int SEARCH_MIN_EFFECTIVE = 16;

    public static final int BAND_L = 8000;
    public static final int BAND_S = 4500;
    public static final int BAND_C = 2000;
    public static final int BAND_X = 7000;

    public static final int FCR_LOCK_MAX = 9000;
    public static final int AIRBORNE_SEARCH = 8000;
    public static final int AIRBORNE_LOCK = 7000;

    public static final int MISSILE_WARN_MAX = 3000;
    /** RWR 来袭：只报朝本舰飞来的弹药，不是附近任意飞行物 */
    public static final int ESM_MISSILE = 3000;
    /** RWR 被搜索雷达照射 */
    public static final int ESM_SEARCH_RADAR = 8000;
    /** RWR 被火控雷达锁定 */
    public static final int ESM_FCR = 6000;

    /** VS 船体可见/加载目标（格）；固定默认，不再对齐 Distant Horizons。 */
    private static volatile double vsShipVisual = 4000.0;

    public static double vsShipVisual() {
        return vsShipVisual;
    }

    public static void setVsShipVisual(double blocks) {
        if (blocks < 256.0) blocks = 256.0;
        vsShipVisual = blocks;
    }

    /** @deprecated 用 {@link #vsShipVisual()}；保留常量名兼容旧引用 */
    @Deprecated
    public static final double VS_SHIP_VISUAL = 4000.0;

    /** IR-1 (user 10-26 "射程太近"): 2500 from the launch point; a 900-block tail lock needs a ~1300+ block chase path. */
    public static final float CLOSE_AAM_FLY = 2500f;
    public static final float CLOSE_AAM_LOCK = 600f;
    // Travel budgets shared by fire control and the projectile, separate from thermal lock ranges.
    public static final float CLOSE_AAM_1_FLY = 1600f;
    public static final float CLOSE_AAM_2_FLY = 2200f;
    public static final float CLOSE_AAM_3_FLY = 2400f;
    public static final double CLOSE_AAM_1_MAX_BPT = 6.2;
    public static final double CLOSE_AAM_3_MAX_BPT = 7.0;

    public static float closeAamFly(int rackKind) {
        return switch (rackKind) {
            case 13, 80 -> CLOSE_AAM_1_FLY;
            case 16, 81, 82 -> CLOSE_AAM_2_FLY;
            case 88 -> CLOSE_AAM_3_FLY;
            default -> CLOSE_AAM_FLY;
        };
    }

    /** 舰载防空：红外弹 */
    public static final float AA_IR_FLY = 1500f;
    public static final float AA_IR_LOCK = 400f;
    /** 舰载防空：红外+雷达双模 */
    public static final float AA_DUAL_FLY = 4000f;
    public static final float AA_DUAL_LOCK = 4000f;

    public static final float MEDIUM_AAM_FLY = 5000f;
    public static final float MEDIUM_AAM_LOCK = 5000f;
    public static final float MEDIUM_RADAR_A_FLY = 5200f;
    public static final float MEDIUM_RADAR_D_FLY = 7200f;
    public static final float MEDIUM_RADAR_D_LOCK = 7000f;
    public static final float MEDIUM_RADAR_A_PITBULL = 2600f;
    public static final float MEDIUM_RADAR_D_PITBULL = 3600f;

    public static final float FAR_AAM_FLY = 8000f;
    /** 火控支持的锁定/中制导距离；超过后主动+惯导 */
    public static final float FAR_AAM_FCR_LOCK = 5000f;
    public static final float FAR_AAM_ACTIVE_AFTER = 5000f;

    public static final float ARM_FLY = 4000f;
    public static final float ARM_FLY_WITH_LOCK = 6000f;
    public static final float ARM_LOCK = 4000f;

    public static final float AGM_FLY = 2000f;
    public static final float LMUR_FLY = 2800f;
    public static final float AGM_LOCK = 2000f;

    public static final float CRUISE_FLY = 8000f;
    public static final float CRUISE_LOCK = 8000f;
    /** GPS 远距水平巡航：速度插值除数，越大越钝（原 15） */
    public static final double CRUISE_TURN_FAR = 22.0;
    /** GPS 末端俯冲：除数越大越钝（原 10） */
    public static final double CRUISE_TURN_NEAR = 18.0;
    /** MITL：巡航不再夹到 3.2；除数越大越钝 */
    public static final double CRUISE_MITL_TURN = 18.0;
    /** VS 锁舰角速度（度/tick，原 2.2） */
    public static final double CRUISE_VS_TURN_DEG = 1.4;

    public static final float APS_INTERCEPT = 400f;
    /** 近防炮末层包线（格）；短于 VLS 400 */
    public static final float CIWS_RANGE = 180f;
    /** 近防炮打 TAOV AI 飞机 / 可选敌队 VS 舰体（格）；弹药仍用 CIWS_RANGE */
    public static final float CIWS_AIR_RANGE = 125f;
    /** 近防炮每次计数命中扣 TAOV AI 飞机血条的比例（用户 11-04：原 0.012 太低，持续命中约 4 秒才落，现约 1.7 秒） */
    public static final double CIWS_AIR_HP_SHARE = 0.03;
    /** 近防炮命中 AI 飞机时机体方块的破坏量（原 12） */
    public static final int CIWS_AIR_CELL_DAMAGE = 20;
    /** 导弹击毁所需 hitscan 命中（原 12） */
    public static final int CIWS_HITS_MISSILE = 16;
    /** CBC / CBCMS 大口径炮弹：过境快，命中需求低于导弹 */
    public static final int CIWS_HITS_SHELL = 8;
    /** 航弹/JDAM 击毁所需命中（原与导弹同为 12） */
    public static final int CIWS_HITS_BOMB = 28;
    /** 航弹单发命中率再乘（导弹不乘） */
    public static final float CIWS_PK_BOMB_SCALE = 0.60f;
    /** 机炮/破片一轮算几发 CIWS 当量 */
    public static final float AIRBURST_AUTO_HITS = 1.0f;
    /** 大口径实体弹一轮当量（一发打掉导弹，航弹约两发） */
    public static final float AIRBURST_BIG_HITS = 40.0f;
    /** 弹道×弹药盒膨胀（格），机炮高速弹需要一点容差 */
    public static final double AIRBURST_HIT_PAD = 1.85;

    /** 垂发高爆满油水平包线（格） */
    public static final float VLS_HE_FLY = 6000f;
    /** 垂发集束满油水平包线（格） */
    public static final float VLS_CLUSTER_FLY = 5000f;
    /** 垂发防空：飞距/射程对齐远距空空 {@link #FAR_AAM_FLY}。 */
    public static final float VLS_SAM_FLY = FAR_AAM_FLY;
    public static final float VLS_SAM_LOCK = FAR_AAM_FLY;
    /**
     * 垂发防空自身极速（格/tick）。对照火控模块 SAM {@code OrdinanceBallisticFlight.SAM_SPEED=7.0}，
     * 不要拿高空突防 {@code HIGH_CRUISE}/{@code HIGH_MAX}（12/18）当 SAM 极速。
     */
    // Game Mach 1 = 100 m/s; authored BPT precedes WORLD_DEFAULT (2.5 speed / 2 accel).
    // Default caps: SAM 350, far AAM 400, medium AAM 300, IR 330 m/s.
    public static final double VLS_SAM_MAX_BPT = 7.00;
    public static final double VLS_SAM_THRUST = 0.18;
    /** 远距空空：加速度与垂发防空相同；默认自身上限400 m/s，再叠发射平台 VS 速度。 */
    public static final double FAR_AAM_MAX_BPT = 8.00;
    public static final double FAR_AAM_THRUST = VLS_SAM_THRUST;
    /** 近距/中距空空：加速度慢于远距空空。 */
    public static final double AAM_MAX_BPT = 6.00;
    public static final double AAM_THRUST = 0.10;
    public static final double MEDIUM_RADAR_A_MAX_BPT = 7.20;
    public static final double MEDIUM_RADAR_A_THRUST = 0.12;
    public static final double MEDIUM_RADAR_D_MAX_BPT = 8.20;
    public static final double MEDIUM_RADAR_D_THRUST = 0.15;
    /** 红外格斗弹与舰空双模（红外+雷达）自身极速。 */
    public static final double IR_AAM_MAX_BPT = 6.60;
    public static final float VLS_FULL_FLY = VLS_HE_FLY;

    public static float vlsFullFly(int kind) {
        return switch (kind & 0xFF) {
            case 11 -> VLS_CLUSTER_FLY;
            case 12 -> VLS_SAM_FLY;
            default -> VLS_HE_FLY;
        };
    }

    public static float vlsFullFly(net.minecraft.world.entity.Entity e) {
        if (e == null) return VLS_HE_FLY;
        String n = e.getClass().getName().toLowerCase();
        if (com.yourname.radaraddon.guidance.aam.AamKind.isVlsSamName(n)) return VLS_SAM_FLY;
        if (com.yourname.radaraddon.guidance.aam.AamKind.isVlsClusterName(n)) return VLS_CLUSTER_FLY;
        return VLS_HE_FLY;
    }

    public static final byte KIND_MEDIUM_AAM = 20;
}

