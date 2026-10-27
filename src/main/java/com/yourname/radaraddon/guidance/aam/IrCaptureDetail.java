package com.yourname.radaraddon.guidance.aam;

import java.util.Locale;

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
            case IrCaptureRules.MISMATCH -> "MISM";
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

    /** 判定码加上导致它的那项测量，例如 "FOV 23.4>18.0" 或 "COLD H0<15000"。 */
    public static String of(int code, IrCaptureView v, double coldGate) {
        String head = shortCode(code);
        if (v == null) return head;
        String tail = switch (code) {
            case IrCaptureRules.FOV -> v.range > v.maxRange
                    ? String.format(Locale.ROOT, "R%.0f>%.0f", v.range, v.maxRange)
                    : String.format(Locale.ROOT, "%.1f>%.1f", v.angle, v.cone);
            case IrCaptureRules.COLD -> String.format(Locale.ROOT, "H%.0f<%.0f", v.heat, coldGate);
            case IrCaptureRules.OCCLUDED, IrCaptureRules.WARMUP, IrCaptureRules.CAPTURED ->
                    String.format(Locale.ROOT, "%.1f/%.1f R%.0f H%.0f", v.angle, v.cone, v.range, v.heat);
            default -> "";
        };
        return clip(tail.isEmpty() ? head : head + " " + tail);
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
