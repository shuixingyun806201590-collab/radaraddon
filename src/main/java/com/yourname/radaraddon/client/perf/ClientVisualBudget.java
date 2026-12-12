package com.yourname.radaraddon.client.perf;

public final class ClientVisualBudget {
    private ClientVisualBudget() {}

    // Limit new cosmetic streaks before constructing particles or starting future collision work.
    // Existing particles finish naturally. Keep a quarter of capacity for metal impact sparks.
    public static int streaks(int tier, int active, int requested, boolean secondary) {
        int cap = tier >= 2 ? 48 : tier == 1 ? 192 : 512;
        if (!secondary) cap -= cap / 4;
        int divisor = tier >= 2 ? 8 : tier == 1 ? 2 : 1;
        return Math.max(0, Math.min(cap - active, (requested + divisor - 1) / divisor));
    }

    public static boolean defer(int tier, int id, long tick, double distanceSquared, double motionSquared) {
        if (tier <= 0 || !(motionSquared < 1.0e-6)) return false;
        int radius = tier == 2 ? 24 : 40;
        int mask = tier == 2 ? 3 : 1;
        return distanceSquared > radius * radius && ((tick + id) & mask) != 0;
    }
}
