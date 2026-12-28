package com.yourname.radaraddon.campaign;

/** The overworld date, shared by the newspaper, desk radar and their countdowns.
 * A night skip advances the edition. Opening a screen never advances this clock. */
public final class DispatchDay {
    public static final long TICKS = 24_000L;

    private DispatchDay() {}

    public static long of(long dayTime) {
        return Math.max(0, dayTime) / TICKS;
    }

    public static int secondsLeft(long dayTime) {
        return (int)((TICKS - Math.floorMod(dayTime, TICKS) + 19) / 20);
    }
}
