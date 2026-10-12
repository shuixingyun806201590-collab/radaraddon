package com.yourname.radaraddon.magazine;

/**
 * 装填速度：更近 + 更大 → 更快；递减，硬顶 3×。
 */
public final class MagazineReloadMath {

    private MagazineReloadMath() {}

    /** 1× 时两次成功插入之间的基础间隔（tick） */
    public static final int BASE_INTERVAL_TICKS = 16;

    /** 速度倍率硬顶（= 300%） */
    public static final double MAX_SPEED = 3.0;

    /** 距离超过此值（方块）时距离项归零 */
    public static final double DIST_FALL_OFF = 48.0;

    /** 体积项半饱和体积（越大越慢逼近满分） */
    public static final double VOLUME_HALF = 32.0;

    /**
     * @param volume  弹药库连通体积
     * @param dist    库控制器到炮架的造船坐标距离
     * @return 速度倍率 ∈ [1, {@link #MAX_SPEED}]
     */
    public static double speedMultiplier(int volume, double dist) {
        double v = Math.max(1, volume);
        double volumeFactor = 1.0 - Math.exp(-v / VOLUME_HALF); // 0..~1
        double d = Math.max(0.0, dist);
        double distFactor = 1.0 - Math.min(1.0, d / DIST_FALL_OFF); // 1 at 0, 0 at falloff+
        // 体积与距离各占一半加成预算（最多 +200% → 总计 3×）
        double bonus = 0.5 * volumeFactor + 0.5 * distFactor;
        return Math.min(MAX_SPEED, 1.0 + 2.0 * bonus);
    }

    /** 成功插入后该炮架的冷却 tick（至少 1） */
    public static int cooldownTicks(int volume, double dist) {
        double speed = speedMultiplier(volume, dist);
        return Math.max(1, (int) Math.round(BASE_INTERVAL_TICKS / speed));
    }
}
