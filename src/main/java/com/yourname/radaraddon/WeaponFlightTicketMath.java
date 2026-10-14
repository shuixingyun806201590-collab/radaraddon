package com.yourname.radaraddon;

/**
 * 飞行票半径。G2 出数之前导弹固定 4、航弹固定 2，不按速度缩小。
 * 旧票在新票挂上之后再过 {@link #RELEASE_DELAY} tick 释放。
 * 独立顶层类，禁止挂在 EventBus 的 {@code WeaponFlightChunkSupport} 上。
 */
public final class WeaponFlightTicketMath {
    public static final int MISSILE_RADIUS = 4;
    public static final int BOMB_RADIUS = 2;
    public static final int RELEASE_DELAY = 20;

    private WeaponFlightTicketMath() {}

    public static int radius(double vx, double vz, boolean bomb) {
        return bomb ? BOMB_RADIUS : MISSILE_RADIUS;
    }

    /** 新中心已经挂上之后，旧中心到这个 tick 再摘。 */
    public static long releaseAt(long now) {
        return now + RELEASE_DELAY;
    }

    public static boolean due(long now, long releaseAt) {
        return releaseAt <= now;
    }
}
