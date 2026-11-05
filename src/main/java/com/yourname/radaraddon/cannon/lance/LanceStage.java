package com.yourname.radaraddon.cannon.lance;

/**
 * 光束颜色阶段（LANCE-1）：红 → 黄 → 白 → 淡蓝（过载）。下标即网络字节，只追加不重排。
 * 顶层枚举（网络字段/渲染用数据类型按 AGENTS.md 用顶层类）。纯 Java。
 */
public enum LanceStage {
    NONE(0, 0x000000, 0x000000),
    RED(1, 0xFF3A22, 0xFFE4DC),
    YELLOW(2, 0xFFC832, 0xFFF8E4),
    WHITE(3, 0xF4F4FF, 0xFFFFFF),
    BLUE(4, 0x8FD4FF, 0xF2FBFF);

    public final int index;
    /** 光柱外壳色 / 内芯色（0xRRGGBB）。LANCE-2：按美术演示光束材质“白芯 + 色边”，内芯各阶段都近白，边色随阶段。 */
    public final int shell;
    public final int core;

    LanceStage(int index, int shell, int core) {
        this.index = index;
        this.shell = shell;
        this.core = core;
    }

    public static LanceStage of(int index) {
        LanceStage[] v = values();
        return index >= 0 && index < v.length ? v[index] : NONE;
    }
}
