package com.yourname.radaraddon.guidance;

/**
 * 挂架 kind 里被称为炸弹的分类。无舵航弹 {@link #mayChaseAircraft} 恒为 false。
 * 玩家口头型号没有单独实体名时，仍按 kind 归类，不套空空追踪。
 */
public final class BombRoleCatalog {

    public static final int NOT_BOMB = 0;
    public static final int DUMB = 1;
    public static final int GUIDED = 2;

    private BombRoleCatalog() {}

    public static int role(int kind) {
        if (kind == 23 || kind == 24 || kind == 25 || kind == 26 || kind == 27
                || kind == 36 || kind == 37 || kind == 38 || kind == 44 || kind == 45) return DUMB;
        if (kind == 3 || kind == 4 || kind == 6 || kind == 22 || kind == 30) return GUIDED;
        return NOT_BOMB;
    }

    public static boolean mayChaseAircraft(int kind) {
        return false;
    }
}
