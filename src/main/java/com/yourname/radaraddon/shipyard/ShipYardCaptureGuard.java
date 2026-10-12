package com.yourname.radaraddon.shipyard;

/**
 * 入库捕获 / 删船期间禁止方块掉落。
 * Create 拆装与动能冲突会 {@code destroyBlock(pos, true)}，船坞掉落映射到世界，
 * 表现为认领入库后地上一堆火控/齿轮箱掉落物。
 */
public final class ShipYardCaptureGuard {

    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private ShipYardCaptureGuard() {}

    public static void begin() {
        DEPTH.set(DEPTH.get() + 1);
    }

    public static void end() {
        int d = DEPTH.get() - 1;
        if (d <= 0) {
            DEPTH.remove();
        } else {
            DEPTH.set(d);
        }
    }

    public static boolean isActive() {
        Integer d = DEPTH.get();
        return d != null && d > 0;
    }

    public static void run(Runnable action) {
        begin();
        try {
            action.run();
        } finally {
            end();
        }
    }
}
