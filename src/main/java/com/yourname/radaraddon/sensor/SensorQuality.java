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
    public final int stepsUsed;
    public final int stepBudget;
    public final double baseStep;
    public final double growth;
    public final int azStride;
    public final int targetsConsidered, targetsEvaluated, targetBudget;
    public final float targetCoverage01;

    public SensorQuality(boolean budgetExhausted, int raysUsed, int raysBudget, float coverage01, boolean lookDown) {
        this(budgetExhausted, raysUsed, raysBudget, coverage01, lookDown, false, false, false);
    }

    public SensorQuality(boolean budgetExhausted, int raysUsed, int raysBudget, float coverage01, boolean lookDown,
                         boolean raining, boolean ducting, boolean thunderNoise) {
        this(budgetExhausted, raysUsed, raysBudget, coverage01, lookDown, raining, ducting, thunderNoise,
                0, 0, 0, 0, 0);
    }

    public SensorQuality(boolean budgetExhausted, int raysUsed, int raysBudget, float coverage01, boolean lookDown,
                         boolean raining, boolean ducting, boolean thunderNoise,
                         int stepsUsed, int stepBudget, double baseStep, double growth, int azStride) {
        this(budgetExhausted, raysUsed, raysBudget, coverage01, lookDown, raining, ducting, thunderNoise,
                stepsUsed, stepBudget, baseStep, growth, azStride, 0, 0, 0);
    }

    public SensorQuality(boolean budgetExhausted, int raysUsed, int raysBudget, float coverage01, boolean lookDown,
                         boolean raining, boolean ducting, boolean thunderNoise,
                         int stepsUsed, int stepBudget, double baseStep, double growth, int azStride,
                         int targetsConsidered, int targetsEvaluated, int targetBudget) {
        this.budgetExhausted = budgetExhausted;
        this.raysUsed = Math.max(0, raysUsed);
        this.raysBudget = Math.max(1, raysBudget);
        this.coverage01 = coverage01 < 0 ? 0 : (coverage01 > 1 ? 1 : coverage01);
        this.lookDown = lookDown;
        this.raining = raining;
        this.ducting = ducting;
        this.thunderNoise = thunderNoise;
        this.stepsUsed = Math.max(0, stepsUsed);
        this.stepBudget = Math.max(0, stepBudget);
        this.baseStep = baseStep;
        this.growth = growth;
        this.azStride = Math.max(0, azStride);
        this.targetsConsidered = Math.max(0, targetsConsidered);
        this.targetsEvaluated = Math.max(0, targetsEvaluated);
        this.targetBudget = Math.max(0, targetBudget);
        this.targetCoverage01 = this.targetsConsidered == 0 ? 1f
                : Math.min(1f, this.targetsEvaluated / (float) this.targetsConsidered);
    }

    public static SensorQuality empty() {
        return new SensorQuality(false, 0, 1, 0f, false);
    }
}
