package com.yourname.radaraddon.client;

/** 扫射显示预算；与伤害、命中判定无关。 */
public final class StrafeFxBudget {
    public static final int MAX_BURSTS = 96, MAX_PER_TICK = 8, LIFE = 16;
    private long tick = Long.MIN_VALUE;
    private int used;

    public void clear() { tick = Long.MIN_VALUE; used = 0; }

    public boolean admit(long now, int active) {
        if (now != tick) { tick = now; used = 0; }
        if (active >= MAX_BURSTS || used >= MAX_PER_TICK) return false;
        used++;
        return true;
    }

    public static float fade(double age, double distance) {
        if (!Double.isFinite(age) || !Double.isFinite(distance) || age < 0 || age >= LIFE) return 0;
        double near = Math.max(0, Math.min(1, (distance - 0.75) / 2));
        double far = Math.max(0, Math.min(1, (256 - distance) / 48));
        return (float) ((1 - age / LIFE) * near * far);
    }
}
