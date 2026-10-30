package com.yourname.radaraddon.console;

/**
 * 面板三种形态（TK-007 §1.1）。竖板 FACING 水平；台面 FACING=UP + ORIENTATION 定"上"；斜台 FACING 水平、面向 FACING 倾斜 30°。
 * 顶层枚举：{@code ConsoleHit} / 渲染器 / 方块共用，不得做成内部类。
 */
public enum ConsolePanelKind {
    WALL("console_panel_wall"),
    DESK("console_panel_desk"),
    SLANT("console_panel_slant");

    /** Registry ID（前缀 radaraddon:）。 */
    public final String id;

    ConsolePanelKind(String id) {
        this.id = id;
    }

    /** 斜台与竖直方向的夹角。 */
    public static final double SLANT_DEG = 30.0;
}
