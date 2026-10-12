package com.yourname.radaraddon.gal;

/**
 * 教程右侧滑动目录。独立顶层类，禁止塞进 Screen。
 */
public final class GalTutorialToc {

    private GalTutorialToc() {}

    public static final int SIZE = 5;

    public static boolean applies(String scriptId) {
        if (scriptId == null || scriptId.isBlank()) return false;
        return scriptId.startsWith("tutorial");
    }

    public static String num(int i) {
        return switch (i) {
            case 0 -> "01";
            case 1 -> "02";
            case 2 -> "03";
            case 3 -> "04";
            case 4 -> "05";
            default -> "--";
        };
    }

    public static String title(int i) {
        return switch (i) {
            case 0 -> "简易雷达站";
            case 1 -> "基础发射单元";
            case 2 -> "IFF · A射B导";
            case 3 -> "垂发导弹";
            case 4 -> "以后的课";
            default -> "";
        };
    }

    public static String sub(int i) {
        return switch (i) {
            case 0 -> "天线 · 馈源 · 搜索 · 火控";
            case 1 -> "跟踪 · 挂架 · 底座 · 击落";
            case 2 -> "ANT · SHR · FTT";
            case 3 -> "注油 · 火控 · GPS指示器";
            case 4 -> "声纳 · 反导";
            default -> "";
        };
    }

    public static String script(int i) {
        return switch (i) {
            case 0 -> "tutorial_radar";
            case 1 -> "tutorial_launch";
            case 2 -> "tutorial_iff";
            case 3 -> "tutorial_vls";
            default -> "";
        };
    }

    public static String media(int i) {
        return switch (i) {
            case 0 -> "lesson:radar_station";
            case 1 -> "lesson:launch_unit";
            case 2 -> "lesson:iff";
            case 3 -> "lesson:vls";
            default -> "";
        };
    }

    public static boolean locked(int i) {
        return i < 0 || i >= 4;
    }

    public static int indexOf(String scriptId) {
        if (scriptId == null) return -1;
        for (int i = 0; i < SIZE; i++) {
            if (scriptId.equals(script(i))) return i;
        }
        return -1;
    }
}
