package com.yourname.radaraddon.bread.procedures;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.LevelAccessor;

public class HighexplosiveguidedtorpedotanshetrailProcedure {
    public static void execute(LevelAccessor world, double x, double y, double z, Entity immediatesourceentity) {
        com.yourname.radaraddon.torpedo.TorpedoFlight.tick(immediatesourceentity, true);
    }
}
