package com.yourname.radaraddon.guidance.aam;

import java.util.concurrent.ConcurrentHashMap;

/** 雷达提示在服务端被连续看到的 tick。换目标就重新计。 */
public final class IrCueClock {

    private static final ConcurrentHashMap<IrCueKey, Long> FIRST = new ConcurrentHashMap<>();

    private IrCueClock() {}

    public static int heldTicks(long player, long ship, long gameTime) {
        if (player == 0L || ship == 0L) return 0;
        IrCueKey key = new IrCueKey(player, ship);
        Long first = FIRST.putIfAbsent(key, gameTime);
        if (first == null) return 0;
        long age = gameTime - first;
        if (age < 0L) {
            FIRST.put(key, gameTime);
            return 0;
        }
        if (age > 100000L) return 100000;
        return (int) age;
    }

    public static void clear() {
        FIRST.clear();
    }
}
