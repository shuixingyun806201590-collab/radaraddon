package com.yourname.radaraddon.client.perf;

public final class ClientVisualBudget {
    private ClientVisualBudget() {}

    public static boolean defer(int tier, int id, long tick, double distanceSquared, double motionSquared) {
        if (tier <= 0 || !(motionSquared < 1.0e-6)) return false;
        int radius = tier == 2 ? 24 : 40;
        int mask = tier == 2 ? 3 : 1;
        return distanceSquared > radius * radius && ((tick + id) & mask) != 0;
    }
}
