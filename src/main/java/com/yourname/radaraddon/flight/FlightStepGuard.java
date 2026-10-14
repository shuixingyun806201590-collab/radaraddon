package com.yourname.radaraddon.flight;

/** 同一游戏刻只保留不旧于当前结果的飞行写回。过期异步结果不能盖掉本刻同步结果。 */
public final class FlightStepGuard {

    private FlightStepGuard() {}

    public static boolean accept(long steppedTick, long steppedWrite, long writeTick, long now) {
        if (writeTick < 0L || now < 0L || writeTick > now) return false;
        if (now - writeTick > 1L) return false;
        return steppedTick != now || writeTick >= steppedWrite;
    }
}
