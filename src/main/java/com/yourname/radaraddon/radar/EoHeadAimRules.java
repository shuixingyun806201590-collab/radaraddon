package com.yourname.radaraddon.radar;

/**
 * 光电头瞄（AR-1，纯计算）：替代旧的“装了光电吊舱 500 格内强制点亮”。
 * 玩家准星对准 {@link #RANGE} 内、准星锥内、视线不被挡的非友方目标，按 F 光电锁定；
 * 锁显示在机载雷达 HUD 上（绿框），不发射频、不进对方 RWR。
 */
public final class EoHeadAimRules {
    public static final double RANGE = 400.0;
    /** 已上的锁到这个距离才拆。 */
    public static final double HOLD_RANGE = 440.0;
    public static final double MIN_RANGE = 3.0;
    /** 客户端吸附候选的准星锥（半角，度）。 */
    public static final double CLIENT_CONE_DEG = 4.0;
    /** 服务端校验放宽到这个，容忍一包延迟和船体中心偏差。 */
    public static final double SERVER_CONE_DEG = 8.0;
    /** 按 F 后方框闪烁多久才发锁定请求（毫秒）。 */
    public static final int LOCK_FLASH_MS = 700;
    /** 已锁目标视线被挡这么多 tick 才拆（短暂掠过山脊不丢）。 */
    public static final int LOS_MISS_TICKS = 20;

    public static final int OK = 0;
    public static final int NO_POD = 1;
    public static final int AIM_OFF = 2;
    public static final int OUT_OF_RANGE = 3;
    public static final int OFF_CONE = 4;
    public static final int NO_LOS = 5;
    public static final int FRIEND = 6;
    public static final int OWN = 7;
    public static final int NO_TARGET = 8;

    private EoHeadAimRules() {}

    public static int acquire(boolean aimOn, boolean pod, boolean target, boolean own, boolean friend,
                              double dist, double coneDeg, boolean los) {
        if (!pod) return NO_POD;
        if (!aimOn) return AIM_OFF;
        if (!target) return NO_TARGET;
        if (own) return OWN;
        if (friend) return FRIEND;
        if (!(dist >= MIN_RANGE && dist <= RANGE)) return OUT_OF_RANGE;
        if (!(coneDeg <= SERVER_CONE_DEG)) return OFF_CONE;
        if (!los) return NO_LOS;
        return OK;
    }

    /** 已上的锁：不再看准星锥（吊舱跟踪），只看吊舱、距离、友方和视线遮挡时长。 */
    public static int hold(boolean aimOn, boolean pod, boolean target, boolean friend, double dist, int losMissTicks) {
        if (!pod) return NO_POD;
        if (!aimOn) return AIM_OFF;
        if (!target) return NO_TARGET;
        if (friend) return FRIEND;
        if (!(dist <= HOLD_RANGE)) return OUT_OF_RANGE;
        if (losMissTicks > LOS_MISS_TICKS) return NO_LOS;
        return OK;
    }

    /**
     * 会照射目标的锁（进雷达登记 / RWR 锁定告警 / 数据链 / STT 聚焦）：只有雷达锁，光电锁永远不在里面。
     */
    public static java.util.List<Long> radiated(java.util.List<Long> radarLocks, long eoLock) {
        return radarLocks == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(radarLocks);
    }

    /** 火控/导弹取目标：雷达锁优先；没有雷达锁时用光电锁。 */
    public static java.util.List<Long> fireControl(java.util.List<Long> radarLocks, long eoLock) {
        if ((radarLocks == null || radarLocks.isEmpty()) && eoLock != 0L) {
            java.util.List<Long> one = new java.util.ArrayList<>();
            one.add(eoLock);
            return one;
        }
        return radiated(radarLocks, eoLock);
    }

    /** 眼睛→目标 与 视线 的夹角（度）。 */
    public static double coneDeg(double ex, double ey, double ez, double lx, double ly, double lz,
                                 double tx, double ty, double tz) {
        double dx = tx - ex, dy = ty - ey, dz = tz - ez;
        double dl = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (dl < 1e-6 || ll < 1e-9) return 180.0;
        double c = (dx * lx + dy * ly + dz * lz) / (dl * ll);
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, c))));
    }

    public static String message(int code) {
        return switch (code) {
            case OK -> "§a光电锁定";
            case NO_POD -> "§e本机没有光电吊舱，头瞄不可用";
            case AIM_OFF -> "§e头瞄未开启";
            case OUT_OF_RANGE -> "§c光电锁定失败：超出 400 格";
            case OFF_CONE -> "§c光电锁定失败：目标不在准星框内";
            case NO_LOS -> "§c光电锁定失败：视线被遮挡";
            case FRIEND -> "§c光电锁定失败：友方目标";
            case OWN -> "§c光电锁定失败：本机部件";
            default -> "§c光电锁定失败：准星下没有目标";
        };
    }
}
