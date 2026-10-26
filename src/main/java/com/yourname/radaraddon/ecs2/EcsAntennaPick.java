package com.yourname.radaraddon.ecs2;

import java.util.List;

/**
 * Antenna recommendation: a real dish on this ship with a feed, not held exclusively by someone else,
 * preferring 360° search and range. Only ranks dishes the directory found; never invents coverage.
 */
public final class EcsAntennaPick {
    public static final int OK = 0, NO_FEED = 1, BUSY = 2, DENIED = 3, OTHER_SHIP = 4;
    public static final String[] REASONS = {"可绑定", "缺馈源", "被他台独占", "无权限/超距", "不在本舰"};

    private EcsAntennaPick() {}

    public static int reason(boolean sameShip, boolean feed, boolean busy, boolean canBind) {
        if (busy) return BUSY;
        if (!canBind) return DENIED;
        if (!feed) return NO_FEED;
        if (!sameShip) return OTHER_SHIP;
        return OK;
    }

    /** Higher is better; negative = not recommendable. */
    public static int score(boolean sameShip, boolean feed, boolean busy, boolean canBind, float rangeM, int drive, float distM) {
        if (busy || !canBind || !feed) return -1;
        double s = Math.min(3000, Math.max(0, rangeM)) / 10.0;      // up to 300 for range
        s += sameShip ? 400 : 0;                                       // own ship first
        s += drive == 0 ? 120 : drive == 1 ? 40 : 0;                   // 360° search suits ECS
        s -= Math.min(100, Math.max(0, distM)) * 0.5;                  // short cable run
        return (int) Math.max(0, Math.round(s));
    }

    /** Index of the recommended option, or -1. */
    public static int best(List<EcsAntennaOption> options) {
        int best = -1;
        for (int i = 0; i < options.size(); i++) {
            EcsAntennaOption o = options.get(i);
            if (o.score() < 0) continue;
            if (best < 0 || o.score() > options.get(best).score()) best = i;
        }
        return best;
    }
}
