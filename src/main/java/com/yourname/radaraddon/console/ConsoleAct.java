package com.yourname.radaraddon.console;

/**
 * 部件操作动作码（{@code ConsoleActPacket.action}，TK-007 §3.8 包 0）。字节序列化，只能追加不能重排。
 * 客户端只发"对哪一格做了什么 + 增量/档位"，绝不发雷达参数（§3.9 / 不变量 4）。
 */
public final class ConsoleAct {

    /** 按钮按下；按住右键时客户端每 tick 重发，服务端 {@link #BUTTON_HOLD_TICKS} 内无重发自动弹起 */
    public static final byte PRESS = 0;
    /** 按钮松开 */
    public static final byte RELEASE = 1;
    /** 拨杆：目标档位（toggle2 0/1，toggle3 -1/0/1） */
    public static final byte TOGGLE_TO = 2;
    /** 档位旋钮：目标档位序号（0..Detents-1）；连续旋钮不接受 */
    public static final byte KNOB_TO = 3;
    /** 连续旋钮 / 手轮：增量（旋钮 0..1 单位，手轮 deg）；服务端夹限 */
    public static final byte WHEEL_DELTA = 4;
    /** CRT 准星点击：value = {@link #packUv} */
    public static final byte CRT_CLICK = 5;
    /** CRT 滚轮：value = ±1 → 亮度 ±0.05 */
    public static final byte CRT_SCROLL = 6;
    /** Shift+滚轮：部件配置档（旋钮档位数 / 灯色 / 端子类型 / 数码格式 / CRT 缩放），value = 目标序号 */
    public static final byte CONFIG_TO = 7;
    /** 操纵杆：目标偏转 x,y ∈ [-1,1]，value = {@link #packUv}((x+1)/2, (y+1)/2)（A4 追加，协议 5） */
    public static final byte STICK_TO = 8;
    public static final int COUNT = 9;

    /** 操纵杆松手回中：最近一次 STICK_TO 后这么多 tick 没有新包就回 0（弹簧） */
    public static final int STICK_HOLD_TICKS = 6;
    /** 服务端自动弹起：最近一次 PRESS 后这么多 tick 没有重发就 Down=false */
    public static final int BUTTON_HOLD_TICKS = 2;
    /** 单包增量上限 */
    public static final float KNOB_DELTA_MAX = 0.25f;
    public static final float WHEEL_DELTA_MAX_DEG = 60f;
    public static final float KNOB_SCROLL_STEP = 0.05f;
    public static final float CRT_BRIGHT_STEP = 0.05f;

    private ConsoleAct() {}

    public static boolean valid(int action) {
        return action >= 0 && action < COUNT;
    }

    public static String name(int action) {
        switch (action) {
            case PRESS: return "PRESS";
            case RELEASE: return "RELEASE";
            case TOGGLE_TO: return "TOGGLE_TO";
            case KNOB_TO: return "KNOB_TO";
            case WHEEL_DELTA: return "WHEEL_DELTA";
            case CRT_CLICK: return "CRT_CLICK";
            case CRT_SCROLL: return "CRT_SCROLL";
            case CONFIG_TO: return "CONFIG_TO";
            case STICK_TO: return "STICK_TO";
            default: return "?" + action;
        }
    }

    /** u,v ∈ [0,1] 各量化到 0..999 打进一个 float（999999 &lt; 2^24，精确）。 */
    public static float packUv(float u, float v) {
        int iu = Math.round(clamp01(u) * 999f);
        int iv = Math.round(clamp01(v) * 999f);
        return (float) (iu * 1000 + iv);
    }

    /** @return {u, v} 或 null（越界/非有限） */
    public static float[] unpackUv(float packed) {
        if (!Float.isFinite(packed) || packed < 0 || packed > 999999f) return null;
        int n = Math.round(packed);
        if (n < 0 || n > 999999) return null;
        return new float[]{(n / 1000) / 999f, (n % 1000) / 999f};
    }

    private static float clamp01(float f) {
        if (!Float.isFinite(f)) return 0f;
        return f < 0 ? 0 : (f > 1 ? 1 : f);
    }
}
