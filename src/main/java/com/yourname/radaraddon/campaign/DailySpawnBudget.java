package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import java.util.function.BooleanSupplier;

public final class DailySpawnBudget {
    private static long tick = -1;
    private static int count;
    private DailySpawnBudget() {}

    public static boolean place(ServerLevel level, String role, BooleanSupplier task) {
        long now = level.getGameTime();
        CampaignSpawnPace pace = DailyMissionActors.pace(level);
        if (now != tick) { count = 0; tick = now; }
        if (count >= 2 || pace.admit(now, role, false, false, true) != CampaignSpawnPace.OK) return false;
        count++;
        long start = System.nanoTime();
        try { return task.getAsBoolean(); }
        finally { pace.spawned(now, role, System.nanoTime()-start); }
    }
}
