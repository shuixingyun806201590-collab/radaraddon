package com.yourname.radaraddon;

/**
 * AGM/航弹飞行票半径：下一 tick 位移覆盖。导弹 2–4，航弹 2。半径 1 是 level 32，只 block-tick。
 * 独立顶层类，禁止挂在 EventBus 的 {@code WeaponFlightChunkSupport} 上。
 */
public final class WeaponFlightTicketMath {
    public static final int MISSILE_MIN = 2;
    public static final int MISSILE_MAX = 4;
    public static final int BOMB_MIN = 2;
    public static final int BOMB_MAX = 2;

    private WeaponFlightTicketMath() {}

    public static int radius(double vx, double vz, boolean bomb) {
        double speed = Math.hypot(vx, vz);
        if (!Double.isFinite(speed)) {
            speed = 0.0;
        }
        int r = (int) Math.ceil(speed / 16.0) + 1;
        int min = bomb ? BOMB_MIN : MISSILE_MIN;
        int max = bomb ? BOMB_MAX : MISSILE_MAX;
        if (r < min) {
            return min;
        }
        if (r > max) {
            return max;
        }
        return r;
    }
}
