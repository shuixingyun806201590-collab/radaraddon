package com.yourname.radaraddon.client.console;

/**
 * 操作台部件 / 线缆用的方块图集贴图（PL-008 A3，A+ 调色板，源 {@code art/radar_console/a3/make_textures.py}）。
 * 路径 = {@code radaraddon:block/console/<path>}；方块图集按 {@code textures/block/} 目录自动收录，无需额外注册。
 * 纯枚举（无 Minecraft 依赖），测试与离线预览共用。只能追加（序号是网格里的贴图号）。
 */
public enum ConsolePartSprite {
    BAKELITE("part_bakelite"),
    CHROME("part_chrome"),
    RUBBER("part_rubber"),
    PAINT("part_paint"),
    KNOB_TOP("part_knob_top"),
    KNOB_SKIRT("part_knob_skirt"),
    BUTTON_RED("part_button_red"),
    BUTTON_RED_PRESSED("part_button_red_pressed"),
    BUTTON_BLACK("part_button_black"),
    BUTTON_BLACK_PRESSED("part_button_black_pressed"),
    LAMP_RED_OFF("part_lamp_red_off"),
    LAMP_RED_ON("part_lamp_red_on"),
    LAMP_GREEN_OFF("part_lamp_green_off"),
    LAMP_GREEN_ON("part_lamp_green_on"),
    LAMP_AMBER_OFF("part_lamp_amber_off"),
    LAMP_AMBER_ON("part_lamp_amber_on"),
    GAUGE_FACE("part_gauge_face"),
    WHEEL("part_wheel"),
    CRT_BEZEL("part_crt_bezel"),
    CRT_GLASS("part_crt_glass"),
    DIGITS_WINDOW("part_digits_window"),
    LABEL_PLATE("part_label_plate"),
    TERMINAL("part_terminal"),
    /** 端子座：灰度圈（乘信号色）+ 黑芯 */
    SOCKET("part_socket"),
    /** 表头 / 数码外壳：机柜同系灰绿漆（A3 r2，用户嫌"黑黑的"） */
    HOUSING("part_housing");

    private static final ConsolePartSprite[] VALUES = values();

    public final String path;

    ConsolePartSprite(String path) {
        this.path = path;
    }

    public static ConsolePartSprite byIndex(int i) {
        return VALUES[i];
    }

    public static int count() {
        return VALUES.length;
    }
}
