package com.yourname.radaraddon.console;

import org.jetbrains.annotations.Nullable;

/**
 * 线缆信号类型（TK-007 §3.2）。字节序列化 = {@link #ordinal()}，与 {@link ConsolePartPortSpec} 的 {@code SIG_*} 码同序：
 * <b>只能追加，不能重排</b>（不变量 3）。{@code D}/{@code P} 为第二/三期占位，不接线。
 * <p>颜色按美术 A1 推荐方案 A+（{@code art/pl008-console-a1} 界面卡 §3.3）：B = BIT 黄、N = ANA 蓝、E = A1 的"PWR"红
 * （D0 没有电源线，这组色给脉冲）、V = VID 黑身 + 琥珀环；第 5 种 T（目标）A1 没画，D2b 定为暗紫，与黑/黄/蓝/红都能区分。
 */
public enum ConsoleSignal {
    /** 开关量：电平，每 tick 有效 */
    B("B", 0xFFC9A227, 0xFF5E4A0C, 0, 1f / 32f, true),
    /** 数值：float + range */
    N("N", 0xFF2F6FA8, 0xFF12304E, 0, 1f / 32f, true),
    /** 事件脉冲：上升沿 1 tick 真 */
    E("E", 0xFFC4392C, 0xFF5A1610, 0, 1f / 32f, true),
    /** 视频句柄 {corePos, kind}，不传像素；值 = kind（1 PPI / 2 A / 3 B） */
    V("V", 0xFF2E302D, 0xFF1C1D1B, 0xFFE0902A, 1f / 16f, false),
    /** 目标指示句柄；第一期值 = shipId（double 精确到 2^53） */
    T("T", 0xFF4A2A6A, 0xFF2A1640, 0, 1f / 32f, false),
    /** 预留：数据链 / 总线 */
    D("D", 0xFF8888AA, 0xFF444455, 0, 1f / 32f, false),
    /** 预留：电源功率 */
    P("P", 0xFFAA4488, 0xFF552244, 0, 1f / 32f, false);

    private static final ConsoleSignal[] VALUES = values();

    public final String code;
    /** 线身基色 ARGB */
    public final int body;
    /** 线身暗色（下沿 / 远处） */
    public final int dark;
    /** 色环（0 = 无；V 用琥珀环区分同轴） */
    public final int ring;
    /** 线宽（方块） */
    public final float width;
    /** 第一期可接线 */
    public final boolean wireable;

    ConsoleSignal(String code, int body, int dark, int ring, float width, boolean wireable) {
        this.code = code;
        this.body = body;
        this.dark = dark;
        this.ring = ring;
        this.width = width;
        this.wireable = wireable;
    }

    public byte toByte() {
        return (byte) ordinal();
    }

    @Nullable
    public static ConsoleSignal byCode(int code) {
        return code >= 0 && code < VALUES.length ? VALUES[code] : null;
    }

    /** 第一期允许接线的类型（B/N/E/V/T）。 */
    public static boolean connectable(@Nullable ConsoleSignal s) {
        return s != null && s.ordinal() <= T.ordinal();
    }

    public static int count() {
        return VALUES.length;
    }
}
