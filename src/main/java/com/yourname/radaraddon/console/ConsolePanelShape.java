package com.yourname.radaraddon.console;

/** 三种面板外形（TK-007 1.1）。格子都是 4×4。 */
public enum ConsolePanelShape {
    /** 竖板：FACING = 面法线（水平四向）。 */
    WALL,
    /** 台面：法线朝上，ORIENTATION = 画面"上"。 */
    DESK,
    /** 斜台：FACING 水平四向，面向后倾 30°。 */
    SLANT
}
