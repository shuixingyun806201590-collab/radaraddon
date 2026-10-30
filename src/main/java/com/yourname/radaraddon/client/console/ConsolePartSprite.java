package com.yourname.radaraddon.client.console;

/**
 * 操作台部件 / 线缆用的方块图集贴图（PL-008 A3，A+ 调色板，源 {@code art/radar_console/a3/make_textures.py}）。
 * 路径 = {@code radaraddon:block/console/<path>}；方块图集按 {@code textures/block/} 目录自动收录，无需额外注册。
 * 纯枚举（无 Minecraft 依赖），测试与离线预览共用。只能追加（序号是网格里的贴图号）。
 */
public enum ConsolePartSprite {
    BAKELITE("part_bakelite", true),
    CHROME("part_chrome", true),
    RUBBER("part_rubber", true),
    PAINT("part_paint", true),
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
    WHEEL("part_wheel", true),
    CRT_BEZEL("part_crt_bezel", true),
    CRT_GLASS("part_crt_glass"),
    DIGITS_WINDOW("part_digits_window"),
    LABEL_PLATE("part_label_plate"),
    TERMINAL("part_terminal"),
    /** 端子座：灰度圈（乘信号色）+ 黑芯 */
    SOCKET("part_socket"),
    /** 表头 / 数码外壳：机柜同系灰绿漆（A3 r2，用户嫌"黑黑的"） */
    HOUSING("part_housing", true),
    /** A4：罩盖（黄黑斜纹） */
    GUARD("part_guard"),
    /** A4：磨砂灯罩（灰度，乘灯色） */
    LENS("part_lens"),
    /** A4：告警字牌玻璃（2:1，内容在贴图上半） */
    ANNUN("part_annunciator");

    private static final ConsolePartSprite[] VALUES = values();

    public final String path;
    /**
     * 材质贴图（胶木 / 镀铬 / 橡胶 / 漆面…）：UV 按几何<b>世界投影</b>、恒定 8 texel/格（= 32 texel/方块，A1 规格），
     * 不按面大小拉伸（A3 r4，用户"色块拉伸"；r6 起密度 16 texel/方块）。非材质 = 贴花（旋钮顶、灯罩、表盘…），按给定矩形整张贴。
     */
    public final boolean material;

    ConsolePartSprite(String path) {
        this(path, false);
    }

    ConsolePartSprite(String path, boolean material) {
        this.path = path;
        this.material = material;
    }

    public static ConsolePartSprite byIndex(int i) {
        return VALUES[i];
    }

    public static int count() {
        return VALUES.length;
    }
}
