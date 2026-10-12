package com.yourname.radaraddon.sensor;

/** Under-sampled ≠ nothing there. */
public final class SensorQuality {
    public final boolean budgetExhausted;
    public final int raysUsed;
    public final int raysBudget;
    public final float coverage01;
    public final boolean lookDown;
    public final boolean raining;
    public final boolean ducting;
    public final boolean thunderNoise;

    public SensorQuality(boolean budgetExhausted, int raysUsed, int raysBudget, float coverage01, boolean lookDown) {
        this(budgetExhausted, raysUsed, raysBudget, coverage01, lookDown, false, false, false);
    }

    public SensorQuality(boolean budgetExhausted, int raysUsed, int raysBudget, float coverage01, boolean lookDown,
                         boolean raining, boolean ducting, boolean thunderNoise) {
        this.budgetExhausted = budgetExhausted;
        this.raysUsed = Math.max(0, raysUsed);
        this.raysBudget = Math.max(1, raysBudget);
        this.coverage01 = coverage01 < 0 ? 0 : (coverage01 > 1 ? 1 : coverage01);
        this.lookDown = lookDown;
        this.raining = raining;
        this.ducting = ducting;
        this.thunderNoise = thunderNoise;
    }

    public static SensorQuality empty() {
        return new SensorQuality(false, 0, 1, 0f, false);
    }
}
