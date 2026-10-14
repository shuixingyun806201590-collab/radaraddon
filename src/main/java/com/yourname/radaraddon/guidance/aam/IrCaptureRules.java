package com.yourname.radaraddon.guidance.aam;

/**
 * 机载红外捕获判定。雷达号只是提示，客户端请求也不是捕获证明。
 * 纯函数，不读世界。
 */
public final class IrCaptureRules {

    public static final int CAPTURED = 0;
    public static final int NONE = 1;
    public static final int MISMATCH = 2;
    public static final int DENIED = 3;
    public static final int OWN = 4;
    public static final int FRIEND = 5;
    public static final int STALE = 6;
    public static final int LOST = 7;
    public static final int FOV = 8;
    public static final int COLD = 9;
    public static final int OCCLUDED = 10;
    public static final int WARMUP = 11;

    public static final int MAX_CUE_AGE = 40;
    public static final int WARMUP_TICKS = 2;

    private IrCaptureRules() {}

    public static int decide(long ownShip, long cue, long request,
                             boolean permitted, boolean rackOnShip, boolean sameDimension, boolean shipPresent,
                             long generation, long seenGeneration, int cueAgeTicks, int warmupTicks,
                             double angleDeg, double halfConeDeg, double range, double maxRange,
                             double heat, double coldGate, boolean occluded, boolean friend) {
        if (request != 0L && cue != 0L && request != cue) return MISMATCH;
        long candidate = request != 0L ? request : cue;
        if (candidate == 0L) return NONE;
        if (!permitted || !rackOnShip || !sameDimension) return DENIED;
        if (ownShip != 0L && candidate == ownShip) return OWN;
        if (friend) return FRIEND;
        if (request == 0L && cueAgeTicks > MAX_CUE_AGE) return STALE;
        if (generation != 0L && seenGeneration != generation) return STALE;
        if (!shipPresent) return LOST;
        if (!Double.isFinite(angleDeg) || !Double.isFinite(range)
                || range > maxRange || angleDeg > halfConeDeg) return FOV;
        if (!(heat >= coldGate)) return COLD;
        if (occluded) return OCCLUDED;
        if (warmupTicks < WARMUP_TICKS) return WARMUP;
        return CAPTURED;
    }

    public static String message(int code) {
        return switch (code) {
            case CAPTURED -> "§a红外已捕获";
            case MISMATCH -> "§c红外目标与雷达不一致";
            case DENIED -> "§c红外发射被拒绝";
            case OWN -> "§c不能锁定本机";
            case FRIEND -> "§c不能锁定友军";
            case STALE -> "§c红外提示已过期";
            case LOST -> "§c红外目标丢失";
            case FOV -> "§c红外不在视场";
            case COLD -> "§c红外目标过冷";
            case OCCLUDED -> "§c红外被遮挡";
            case WARMUP -> "§e红外捕获中";
            default -> "§c红外未锁定";
        };
    }
}
