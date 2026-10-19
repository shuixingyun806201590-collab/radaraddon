package com.yourname.radaraddon.guidance.aam;

/**
 * 红外捕获判定码与提示文本（IR-R2：判定本身由挂架导引头 IrRackJudge 给出）。
 * 纯常量/纯函数，不读世界。
 */
public final class IrCaptureRules {

    public static final int CAPTURED = 0;
    public static final int NONE = 1;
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

    public static String message(int code) {
        return switch (code) {
            case CAPTURED -> "§a红外已捕获";
            case DENIED -> "§c红外发射被拒绝";
            case OWN -> "§c不能锁定本机";
            case FRIEND -> "§c不能锁定友军";
            case STALE -> "§c红外提示已过期";
            case LOST -> "§c红外目标丢失";
            case FOV -> "§c红外不在视场";
            case COLD -> "§c红外目标过冷";
            case OCCLUDED -> "§c红外被遮挡";
            case WARMUP -> "§e红外捕获中";
            case NONE -> "§7红外视场内无热源";
            default -> "§c红外未锁定";
        };
    }
}
