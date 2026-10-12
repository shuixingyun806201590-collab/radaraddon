package com.yourname.radaraddon.arena.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Spawns a minimal VS hull + player helm for native PVP AI bots.
 */
public final class PvpAiHullFactory {

    private PvpAiHullFactory() {}

    /**
     * @return ServerShip or null
     */
    public static Object spawnHull(ServerLevel level, BlockPos origin, boolean air) {
        if (level == null || origin == null) return null;
        int y = origin.getY();
        BlockPos base = new BlockPos(origin.getX(), y, origin.getZ());
        List<BlockPos> placed = new ArrayList<>();

        // 5x3x7 deck of iron + oak frame
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                BlockPos p = base.offset(dx, 0, dz);
                BlockState st = (Math.abs(dx) == 2 || Math.abs(dz) == 3)
                        ? Blocks.OAK_PLANKS.defaultBlockState()
                        : Blocks.IRON_BLOCK.defaultBlockState();
                level.setBlock(p, st, 3);
                placed.add(p);
            }
        }
        // cabin
        for (int dy = 1; dy <= 2; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0 && dy == 2) continue;
                    BlockPos p = base.offset(dx, dy, dz);
                    level.setBlock(p, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                    placed.add(p);
                }
            }
        }
        BlockPos helmPos = base.offset(0, 1, 0);
        // player_helm 已移除：用橡木占位，仅保证船体连通
        level.setBlock(helmPos, Blocks.OAK_PLANKS.defaultBlockState(), 3);
        placed.add(helmPos);

        if (air) {
            // float a bit of wool as "lift" mass marker
            BlockPos lift = base.above(3);
            level.setBlock(lift, Blocks.WHITE_WOOL.defaultBlockState(), 3);
            placed.add(lift);
        }

        Object ship = VS2ShipOps.createShipWithBlocks(level, helmPos, placed);
        if (ship == null) {
            // cleanup on failure
            for (BlockPos p : placed) {
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
            RadarAddonMod.LOGGER.warn("[PvpAi] createShipWithBlocks failed at {}", origin);
        }
        return ship;
    }
}
