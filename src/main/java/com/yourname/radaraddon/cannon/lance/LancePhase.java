package com.yourname.radaraddon.cannon.lance;

/** 光矛状态机阶段。下标即网络字节，只追加不重排。顶层枚举，纯 Java。 */
public enum LancePhase {
    IDLE,
    CHARGING,
    FIRING,
    OVERLOAD,
    COOLING,
    DESTROYED;

    public static LancePhase of(int index) {
        LancePhase[] v = values();
        return index >= 0 && index < v.length ? v[index] : IDLE;
    }

    public boolean beam() {
        return this == FIRING || this == OVERLOAD;
    }
}
