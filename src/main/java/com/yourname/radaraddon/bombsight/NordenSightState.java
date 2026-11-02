package com.yourname.radaraddon.bombsight;

/** NB-1 sight status codes (solution packet) and their HUD words. Pure; top-level type. */
public final class NordenSightState {
    public static final int NO_AIM = 0, SAFE = 1, ARMED = 2, RELEASE = 3, LATE = 4, NO_RACK = 5, NO_SOLUTION = 6, STICK = 7, STALE_AIM = 8;

    private NordenSightState() {}

    public static String word(int s) {
        return switch (s) {
            case NO_AIM -> "未同步";
            case SAFE -> "保险";
            case ARMED -> "待投";
            case RELEASE -> "投弹";
            case LATE -> "过点";
            case NO_RACK -> "无可投挂架";
            case NO_SOLUTION -> "无解";
            case STICK -> "连投中";
            case STALE_AIM -> "同步中断";
            default -> "?";
        };
    }
}
