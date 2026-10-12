package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

public class High_explosive_torpedo_tanshe_trailProcedure {
    public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
        com.yourname.radaraddon.torpedo.TorpedoFlight.tick(immediatesourceentity, false);
    }
}
