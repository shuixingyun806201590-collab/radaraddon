package com.yourname.radaraddon.bread.procedures;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;

public class High_explosive_torpedo_goProcedure {
    public static void execute(LevelAccessor world, double x, double y, double z) {
        com.yourname.radaraddon.torpedo.TorpedoOps.fireDumbTube(world, BlockPos.containing(x, y, z));
    }
}
