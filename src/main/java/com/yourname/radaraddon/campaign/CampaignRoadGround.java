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

    /** What the last KEEP answer was about (block and position), for the "section stopped" log line. */
    String lastKeep() {
        return lastKeep;
    }

    private int keep(String why, BlockState s) {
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
        if (s.isAir()) return AIR;
        if (!s.getFluidState().isEmpty()) return s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock ? FLUID : keep("waterlogged", s); // waterlogged = somebody's block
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
        } else if (!s.is(BlockTags.LOGS)) return false;
        else if (s.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) && s.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) != net.minecraft.core.Direction.Axis.Y) return false; // a trunk stands upright; a log wall lies
        return !CampaignProtection.locked(level, pos) && CampaignBases.clearable(s);
    }

    @Override public int minY() { return level.getMinBuildHeight(); }

    @Override public int maxY() { return level.getMaxBuildHeight() - 1; }
}
