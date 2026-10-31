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

    /** RD-3 round 11: floor() and classify() mean nothing in a chunk that is not loaded. */
    @Override public boolean loaded(int x, int z) {
        return chunk(x, z) != null;
    }

    /** First free y above real ground: heightmap without leaves, then down through trunks, leaves and plants (CampaignBases.ground). */
    @Override public int floor(int x, int z) {
        LevelChunk c = chunk(x, z);
        if (c == null) return level.getMaxBuildHeight();
        int y = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
        while (y > level.getMinBuildHeight() + 1) {
            BlockState b = c.getBlockState(pos.set(x, y - 1, z));
            if (b.is(BlockTags.LOGS) || b.is(BlockTags.LEAVES) || (b.canBeReplaced() && b.getFluidState().isEmpty()) || !b.getFluidState().isEmpty() || (treeName(b) && !b.is(BlockTags.PLANKS))) y--; // round 8: modded branches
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
        // RD-3 round 8 (user: "有些地方的路会被树阻拦然后断开"): modded tree parts (branches, rooty soil, fruit leaves with a block
        // entity, pods hanging in a canopy) failed clearable() and stopped the whole section at every tree
        if (treePart(c, s, x, y, z)) return PLANT;
        // round 11 (log 10-31: sections stopped at create:limestone / ochrum / veridium, kaleidoscope_tavern:wild_grapevine and
        // vintagedelight:salt, each taken for a building to route round; the zones were re-planned 8 times and roads already built
        // went back to terrain): other mods' natural ground and plants, known by the worldgen tags and the vanilla plant classes
        if (!s.hasBlockEntity()) {
            if (naturalGround(s) || DEPOSITS.contains(CampaignRoadStyle.name(s))) return NATURAL;
            if (naturalPlant(s)) return PLANT;
        }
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
        } else if (!s.is(BlockTags.LOGS)) return treePart(c, s, x, y, z) && !CampaignProtection.locked(level, pos);
        else if (s.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) && s.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS) != net.minecraft.core.Direction.Axis.Y
                && !nextToLeaves(c, x, y, z)) return false; // a trunk stands upright; a lying log is a branch only among leaves (jungle), else a wall
        return !CampaignVillages.owns(level, pos) && !CampaignProtection.locked(level, pos) && CampaignBases.clearable(s);
    }

    /**
     * RD-3 round 8: a tree block by name (any mod: leaves, logs/stems, branches, rooty soil), or a non-building block without an
     * block entity hanging in a natural canopy (fruit, pods, modded vines). Persistent leaves and building blocks stay someone's.
     */
    private boolean treePart(LevelChunk c, BlockState s, int x, int y, int z) {
        if (s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) return false;
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)) return true;   // also when a mod gives them a block entity
        if (building(s)) return false;
        if (treeName(s)) return true;
        // round 11 (screenshot: a road broken at a tree with bees round it): a bee nest grows on the trunk of an oak or birch; its
        // block entity made it "someone's" and stopped the section at the tree. A nest against a natural trunk or canopy is the tree's.
        if (s.is(net.minecraft.world.level.block.Blocks.BEE_NEST)) return nextToTrunk(c, x, y, z) || nextToNaturalLeaves(c, x, y, z);
        // fruit, pods and modded vines are small blocks without a block entity; a machine or a full block beside wild leaves is someone's
        if (s.hasBlockEntity() || s.isCollisionShapeFullBlock(level, pos)) return false;
        return nextToNaturalLeaves(c, x, y, z);
    }

    /** Leaves, logs, stems, branches and rooty soil by registry path (Dynamic Trees and the like keep no tags on some of them). */
    static boolean treeName(BlockState s) {
        var key = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if (key == null) return false;
        String id = key.getPath();
        if (id.contains("stripped") || id.contains("plank") || id.contains("door") || id.contains("fence") || id.contains("sign") || id.contains("stairs") || id.contains("slab")) return false;
        return id.endsWith("leaves") || id.endsWith("_log") || id.endsWith("_stem") || id.contains("branch") || id.contains("rooty");
    }

    private static boolean building(BlockState s) {
        return s.is(BlockTags.PLANKS) || s.is(BlockTags.WOOL) || s.is(BlockTags.STAIRS) || s.is(BlockTags.SLABS) || s.is(BlockTags.WALLS) || s.is(BlockTags.FENCES)
                || s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.BEDS) || s.is(net.minecraftforge.common.Tags.Blocks.GLASS) || s.is(net.minecraftforge.common.Tags.Blocks.CHESTS);
    }

    /** Round 13: untagged blocks the pack's world generation lays as ground (log 10-31: Vintage Delight's salt patch puts salt blocks
     *  under its salt layers, 7 sections stopped at them). */
    private static final java.util.Set<String> DEPOSITS = java.util.Set.of("vintagedelight:salt_block");

    /** Stone, earth and sand that world generation lays (mods tag their natural stones for moss, azalea roots, dripstone and ores:
     *  Create's limestone, ochrum, veridium...); building blocks are in none of these tags. */
    private static boolean naturalGround(BlockState s) {
        return s.is(BlockTags.MOSS_REPLACEABLE) || s.is(BlockTags.LUSH_GROUND_REPLACEABLE) || s.is(BlockTags.AZALEA_ROOT_REPLACEABLE)
                || s.is(BlockTags.DRIPSTONE_REPLACEABLE) || s.is(BlockTags.STONE_ORE_REPLACEABLES) || s.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)
                || s.is(BlockTags.BASE_STONE_NETHER) || s.is(net.minecraftforge.common.Tags.Blocks.STONE);
    }

    /** Plants of any mod by their vanilla base class: bushes, crops and wild crops, hanging and climbing vines (Kaleidoscope Tavern's
     *  wild grapevine is a growing plant hung from leaves), lichen, and layers lying on the ground like snow (Vintage Delight's salt). */
    private static boolean naturalPlant(BlockState s) {
        net.minecraft.world.level.block.Block b = s.getBlock();
        return b instanceof net.minecraft.world.level.block.BushBlock || b instanceof net.minecraft.world.level.block.GrowingPlantBlock
                || b instanceof net.minecraft.world.level.block.VineBlock || b instanceof net.minecraft.world.level.block.MultifaceBlock
                || b instanceof net.minecraft.world.level.block.SnowLayerBlock;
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
