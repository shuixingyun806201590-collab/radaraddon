package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;

public class HighexplosiveguidedtorpedogoProcedure {
    public static void execute(LevelAccessor world, double x, double y, double z) {
        com.yourname.radaraddon.torpedo.TorpedoOps.fireGuidedTube(world, BlockPos.containing(x, y, z));
    }
}
