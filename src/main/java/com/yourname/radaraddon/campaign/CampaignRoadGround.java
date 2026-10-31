package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Real ground for the road builder: loaded chunks only (the builder checks every chunk of a section with getChunkNow first;
 * a miss here answers KEEP so the section waits rather than reads through a load). Column classes follow CampaignBases.clearable:
 * natural blocks are PLANT/NATURAL, a player's block, a block entity, bedrock, a campaign component (CampaignProtection.locked)
 * or a VS shipyard chunk is KEEP.
 */
final class CampaignRoadGround implements RoadGroundProbe {
    private final ServerLevel level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    CampaignRoadGround(ServerLevel level) {
        this.level = level;
    }

    private LevelChunk chunk(int x, int z) {
        return level.getChunkSource().getChunkNow(x >> 4, z >> 4);
    }

    /** First free y above real ground: heightmap without leaves, then down through trunks, leaves and plants (CampaignBases.ground). */
    @Override public int floor(int x, int z) {
        LevelChunk c = chunk(x, z);
        if (c == null) return level.getMaxBuildHeight();
        int y = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
        while (y > level.getMinBuildHeight() + 1) {
            BlockState b = c.getBlockState(pos.set(x, y - 1, z));
            if (b.is(BlockTags.LOGS) || b.is(BlockTags.LEAVES) || (b.canBeReplaced() && b.getFluidState().isEmpty()) || !b.getFluidState().isEmpty()) y--;
            else break;
        }
        return y;
    }

    private String lastKeep = "";
    private int lastKeepX, lastKeepZ;
    int lastKeepX() { return lastKeepX; }
    int lastKeepZ() { return lastKeepZ; }

    /** What the last KEEP answer was about (block and position), for the "section stopped" log line. */
    String lastKeep() {
        return lastKeep;
    }

    private int keep(String why, BlockState s) {
        lastKeepX = pos.getX(); lastKeepZ = pos.getZ();
        lastKeep = why + " " + CampaignRoadStyle.name(s) + " at " + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        return KEEP;
    }

    @Override public int classify(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return KEEP;
        LevelChunk c = chunk(x, z);
        if (c == null) return KEEP;
        pos.set(x, y, z);
        if (VS2ReflectionHelper.isShipyardClaimChunk(level, x >> 4, z >> 4)) return keep("shipyard chunk", net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        BlockState s = c.getBlockState(pos);
        if (CampaignVillages.owns(level, pos)) return keep("kept campaign owned", s);
        if (s.isAir()) return AIR;
        if (!s.getFluidState().isEmpty()) {
            if (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) return FLUID;
            // RD-3 (screenshot 10-30: a sea bridge in pieces): seagrass, kelp, sea pickles and coral on the sea floor carry water too.
            // They grew there: water to build through, not a player's waterlogged block (every pier section used to stop on them).
            if (waterPlant(s)) return FLUID;
            return keep("waterlogged", s); // waterlogged = somebody's block
        }
        if (CampaignProtection.locked(level, pos)) return keep("protected", s);
        // RD-3: a block our own roads placed (bridge bricks, walls, stairs where two roads meet) is ours to rebuild, not a player's
        // (log 10-30: sections stopped where a new road met an older one, gaps in the road)
        if (CampaignRoads.placedByRoads(level, pos, s)) return NATURAL;
        if (!CampaignBases.clearable(s)) return keep("kept", s);
        if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.SNOW)) return PLANT;
        return NATURAL;
    }

    /** RD-3: logs and leaves that grew there (persistent leaves were placed by someone), outside protection and shipyards. */
    @Override public boolean tree(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return false;
        LevelChunk c = chunk(x, z);
        if (c == null || VS2ReflectionHelper.isShipyardClaimChunk(level, x >> 4, z >> 4)) return false;
        pos.set(x, y, z);
        BlockState s = c.getBlockState(pos);
        if (s.is(BlockTags.LEAVES)) {
            if (s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) return false;
        } else if (s.is(net.minecraft.world.level.block.Blocks.BAMBOO) || s.is(net.minecraft.world.level.block.Blocks.VINE) || s.is(net.minecraft.world.level.block.Blocks.COCOA)) {
            // RD-3 (jungle screenshot): bamboo, vines and cocoa hang over the road like the canopy
        } else if (!s.is(BlockTags.LOGS)) return false;
        else if (s.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) && s.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) != net.minecraft.core.Direction.Axis.Y
                && !nextToLeaves(c, x, y, z)) return false; // a trunk stands upright; a lying log is a branch only among leaves (jungle), else a wall
        return !CampaignVillages.owns(level, pos) && !CampaignProtection.locked(level, pos) && CampaignBases.clearable(s);
    }

    private boolean nextToLeaves(LevelChunk c, int x, int y, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int[][] d = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] o : d) {
            int nx = x + o[0], nz = z + o[2];
            LevelChunk cc = (nx >> 4) == (x >> 4) && (nz >> 4) == (z >> 4) ? c : chunk(nx, nz);
            if (cc != null && cc.getBlockState(q.set(nx, y + o[1], nz)).is(BlockTags.LEAVES)) return true;
        }
        return false;
    }

    static boolean waterPlant(BlockState s) {
        return s.is(net.minecraft.world.level.block.Blocks.SEAGRASS) || s.is(net.minecraft.world.level.block.Blocks.TALL_SEAGRASS) || s.is(net.minecraft.world.level.block.Blocks.KELP)
                || s.is(net.minecraft.world.level.block.Blocks.KELP_PLANT) || s.is(net.minecraft.world.level.block.Blocks.SEA_PICKLE) || s.is(BlockTags.CORALS)
                || s.is(BlockTags.CORAL_PLANTS) || s.is(BlockTags.WALL_CORALS);
    }

    /** RD-3: sand, gravel and the like (they fall into a cut when what held them is removed). */
    @Override public boolean falls(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return false;
        LevelChunk c = chunk(x, z);
        if (c == null) return false;
        BlockState s = c.getBlockState(pos.set(x, y, z));
        return !CampaignVillages.owns(level, pos) && s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock && CampaignBases.clearable(s) && !CampaignProtection.locked(level, pos);
    }

    @Override public int minY() { return level.getMinBuildHeight(); }

    @Override public int maxY() { return level.getMaxBuildHeight() - 1; }
}
