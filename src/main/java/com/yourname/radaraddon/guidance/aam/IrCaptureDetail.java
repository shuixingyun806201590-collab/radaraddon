package com.yourname.radaraddon.guidance.aam;


/**
 * 红外捕获拒绝原因的短文本，给 HUD 和日志用。只读测量值，不参与判定。
 * 纯函数，不读世界、不引用 Minecraft 类（桩测直接编译）；结果不超过 {@link #MAX_LEN} 字符，可放进回执的 message 字段。
 */
public final class IrCaptureDetail {
    public static final int MAX_LEN = 60;

    private IrCaptureDetail() {}

    public static String shortCode(int code) {
        return switch (code) {
            case IrCaptureRules.CAPTURED -> "CAPT";
            case IrCaptureRules.NONE -> "NONE";
            case IrCaptureRules.DENIED -> "DENY";
            case IrCaptureRules.OWN -> "OWN";
            case IrCaptureRules.FRIEND -> "FRND";
            case IrCaptureRules.STALE -> "STALE";
            case IrCaptureRules.LOST -> "LOST";
            case IrCaptureRules.FOV -> "FOV";
            case IrCaptureRules.COLD -> "COLD";
            case IrCaptureRules.OCCLUDED -> "OCCL";
            case IrCaptureRules.WARMUP -> "WARM";
            default -> "?" + code;
        };
    }

    /** 观测包在判定前就被挡下（距离、同船、挂架种类）时的原因。 */
    public static String guard(String why) {
        return clip("DENY " + (why == null ? "" : why));
    }

    public static String clip(String s) {
        if (s == null) return "";
        return s.length() <= MAX_LEN ? s : s.substring(0, MAX_LEN);
    }
}
