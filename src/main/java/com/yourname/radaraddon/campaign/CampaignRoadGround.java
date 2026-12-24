package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Real ground for the road builder: loaded chunks only (the builder checks every chunk of a section with getChunkNow first;
 * a miss here answers KEEP so the section waits rather than reads through a load). Natural blocks are PLANT/NATURAL. CITY-15
 * (user 11-03: nobody has built where the campaign's roads and towns go): what looks like a player's block (building blocks, a block
 * entity, another mod's block, a waterlogged block, persistent leaves) is cleared like the ground; only a campaign village's block,
 * a campaign component (CampaignProtection.locked), a VS shipyard chunk and an unbreakable block are KEEP.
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

    /** RD-3 round 11: floor() and classify() mean nothing in a chunk that is not loaded. */
    @Override public boolean loaded(int x, int z) {
        return chunk(x, z) != null;
    }

    /** First free y above real ground: heightmap without leaves, then down through trunks, leaves and plants (CampaignBases.ground). */
    @Override public int floor(int x, int z) {
        return floor(chunk(x, z), x, z);
    }

    int floor(LevelChunk c, int x, int z) {
        if (c == null) return level.getMaxBuildHeight();
        int y = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
        while (y > level.getMinBuildHeight() + 1) {
            BlockState b = c.getBlockState(pos.set(x, y - 1, z));
            // A farm irrigation slab carries water but has a solid body at the very top of a cut.
            // Skipping it here caps OP_CLEAR one block too low on shoulders and high banks.
            if (wetSlab(b)) break;
            if (b.is(BlockTags.LOGS) || b.is(BlockTags.LEAVES) || (b.canBeReplaced() && b.getFluidState().isEmpty()) || !b.getFluidState().isEmpty() || (treeName(b) && !b.is(BlockTags.PLANKS)) || tallPlant(b)) y--; // round 8: modded branches; RD-11: bamboo, cane, cactus
            else break;
        }
        return y;
    }

    /**
     * RD-11 (user 11-06 screenshot: a grass or dirt block on top of every bamboo stalk beside a road): plants that stand as columns and
     * are no plant to the vanilla classes or tags - bamboo and its shoot, sugar cane, cactus, a huge mushroom - and other plants
     * (CampaignNatural.plant). The ground lies under them: floor() went down through leaves and trunks but stopped on the bamboo's
     * top, and the road's banks and topsoil were laid there.
     */
    static boolean tallPlant(BlockState b) {
        return b.is(net.minecraft.world.level.block.Blocks.BAMBOO) || b.is(net.minecraft.world.level.block.Blocks.BAMBOO_SAPLING)
                || b.is(net.minecraft.world.level.block.Blocks.SUGAR_CANE) || b.is(net.minecraft.world.level.block.Blocks.CACTUS)
                || b.getBlock() instanceof net.minecraft.world.level.block.HugeMushroomBlock || CampaignNatural.plant(b);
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

    /** For one synchronous slice only. The caller must reacquire after yielding or changing chunks. */
    LevelChunk cityChunk(long key) {
        int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
        LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
        return c == null || VS2ReflectionHelper.isShipyardClaimChunk(level, cx, cz) ? null : c;
    }

    /** Same veto as classify(...) == KEEP && !placedByRoads(...), on a cell from cityChunk().
     * Most cells need no distinction between PLANT and NATURAL. Check live protection even on
     * breakable terrain. For negative hardness preserve all the old tree, road and mod exceptions. */
    boolean cityKeep(LevelChunk c, BlockPos p, BlockState s) {
        if (level.isOutsideBuildHeight(p)) return true;
        if (CampaignVillages.owns(level, p)) return !CampaignRoads.placedByRoads(level, p, s);
        if (s.isAir() || (!s.getFluidState().isEmpty()
                && (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock || waterPlant(s)))) return false;
        if (CampaignProtection.locked(level, p)) return !CampaignRoads.placedByRoads(level, p, s);
        if (!(s.getDestroySpeed(level, p) < 0)) return false;
        if (CampaignRoads.placedByRoads(level, p, s)) return false;
        pos.set(p);
        if (treePart(c, s, p.getX(), p.getY(), p.getZ())) return false;
        return s.hasBlockEntity() || !(CampaignNatural.groundOrDeposit(s) || CampaignNatural.plant(s) || tallPlant(s));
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
            // CITY-15 (user 11-03): a waterlogged block is no longer taken for somebody's; it is built over like the rest below
        }
        if (CampaignProtection.locked(level, pos)) return keep("protected", s);
        // RD-3: a block our own roads placed (bridge bricks, walls, stairs where two roads meet) is ours to rebuild, not a player's
        // (log 10-30: sections stopped where a new road met an older one, gaps in the road)
        if (s.getBlock() instanceof com.yourname.radaraddon.worldgen.continent.TerraceBlock) return NATURAL;
        if (CampaignRoads.placedByRoads(level, pos, s)) return NATURAL;
        // RD-3 round 8 (user: "有些地方的路会被树阻拦然后断开"): modded tree parts (branches, rooty soil, fruit leaves with a block
        // entity, pods hanging in a canopy) failed clearable() and stopped the whole section at every tree
        if (treePart(c, s, x, y, z)) return PLANT;
        // round 11 (log 10-31: sections stopped at create:limestone / ochrum / veridium, kaleidoscope_tavern:wild_grapevine and
        // vintagedelight:salt, each taken for a building to route round; the zones were re-planned 8 times and roads already built
        // went back to terrain): other mods' natural ground and plants, known by the worldgen tags and the vanilla plant classes
        if (!s.hasBlockEntity()) {
            if (CampaignNatural.groundOrDeposit(s)) return NATURAL;
            if (CampaignNatural.plant(s) || tallPlant(s)) return PLANT;   // RD-11: bamboo, cane, cactus are no ground
        }
        // CITY-15 (user 11-03: "目前构建的路和城市 ... 玩家原本在这里放置过方块或者建家的概率基本是0 不用考虑原本有没有玩家放置的方块"):
        // roads and towns are built far from where players have been, so a block that looks built (planks, glass, a block entity,
        // another mod's block) is no longer someone's to route round or plan round: it is cleared like the ground. Only the campaign's
        // own (villages, protected components, shipyards above) and blocks nothing can break (bedrock, barriers, portal frames) stay.
        if (s.getDestroySpeed(level, pos) < 0) return keep("unbreakable", s);
        if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.SNOW)) return PLANT;
        return NATURAL;
    }

    @Override public boolean tree(int x, int y, int z) {
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) return false;
        LevelChunk c = chunk(x, z);
        if (c == null || VS2ReflectionHelper.isShipyardClaimChunk(level, x >> 4, z >> 4)) return false;
        pos.set(x, y, z);
        BlockState s = c.getBlockState(pos);
        if (!clearingLog(s) && !s.is(BlockTags.LEAVES) && !s.is(net.minecraft.world.level.block.Blocks.BAMBOO)
                && !s.is(net.minecraft.world.level.block.Blocks.VINE) && !s.is(net.minecraft.world.level.block.Blocks.COCOA)
                && !treePart(c, s, x, y, z)) return false;
        return !CampaignVillages.owns(level, pos) && !CampaignProtection.locked(level, pos)
                && s.getDestroySpeed(level, pos) >= 0 && !inBuiltTown(level, pos);
    }

    static boolean inBuiltTown(net.minecraft.server.level.ServerLevel level, BlockPos p) {
        CampaignCityData cd = CampaignCityData.get(level);
        for (int k = 0; k < CampaignCityData.SLOTS; k++) {
            if (cd.state[k] != CampaignCityData.BUILT) continue;
            double dx = p.getX() + .5 - cd.x[k], dz = p.getZ() + .5 - cd.z[k];
            if (dx * dx + dz * dz <= (double)cd.radius[k] * cd.radius[k]) return true;
        }
        return false;
    }

    static boolean clearingLog(BlockState s) {
        return s.is(BlockTags.LOGS);
    }

    private boolean treePart(LevelChunk c, BlockState s, int x, int y, int z) {
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) return true;   // CITY-15: persistent leaves too   // also when a mod gives them a block entity
        if (treeName(s)) return true;
        // round 11 (screenshot: a road broken at a tree with bees round it): a bee nest grows on the trunk of an oak or birch; its
        // block entity made it "someone's" and stopped the section at the tree. A nest against a natural trunk or canopy is the tree's.
        if (s.is(net.minecraft.world.level.block.Blocks.BEE_NEST)) return nextToTrunk(c, x, y, z) || nextToNaturalLeaves(c, x, y, z);
        // fruit, pods and modded vines are small blocks without a block entity; a machine or a full block beside wild leaves is someone's
        if (s.hasBlockEntity() || s.isCollisionShapeFullBlock(level, pos)) return false;
        return nextToNaturalLeaves(c, x, y, z);
    }

    /** Leaves, logs, stems, branches and rooty soil by registry path (shared with node pads: {@link CampaignNatural#treeName}). */
    static boolean treeName(BlockState s) {
        return CampaignNatural.treeName(s);
    }

    private boolean nextToTrunk(LevelChunk c, int x, int y, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (int[] o : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int nx = x + o[0], nz = z + o[1];
            LevelChunk cc = (nx >> 4) == (x >> 4) && (nz >> 4) == (z >> 4) ? c : chunk(nx, nz);
            if (cc != null && cc.getBlockState(q.set(nx, y, nz)).is(BlockTags.LOGS)) return true;
        }
        return false;
    }

    private boolean nextToNaturalLeaves(LevelChunk c, int x, int y, int z) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int[][] d = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] o : d) {
            int nx = x + o[0], nz = z + o[2];
            LevelChunk cc = (nx >> 4) == (x >> 4) && (nz >> 4) == (z >> 4) ? c : chunk(nx, nz);
            if (cc == null) continue;
            BlockState b = cc.getBlockState(q.set(nx, y + o[1], nz));
            if (b.is(BlockTags.LEAVES) && !(b.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && b.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT))) return true;
        }
        return false;
    }

    static boolean wetSlab(BlockState s) {
        return (s.getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                || s.getBlock() instanceof com.yourname.radaraddon.worldgen.continent.TerraceBlock)
                && !s.getFluidState().isEmpty();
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
