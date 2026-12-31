package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.worldgen.continent.TerraceBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * One server-thread building. The caller owns site selection, leases and persistence.
 * A zero cursor is a read-only survey. A positive cursor is one plus the next column
 * or body cell, so even a partially committed first column can never be relocated.
 */
final class NodeSiteWork {
    private static final int MAX_WRITES = 256, MAX_READS = 512;
    private static final long SLICE_NS = 1_800_000L;
    private static final int MAX_SLOPE = 18, ABOVE = 48, BELOW = 16;
    private static final int COLUMN = ABOVE + BELOW + 1;
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private final BlockState[] before = new BlockState[COLUMN], after = new BlockState[COLUMN];
    private final int[] dy = new int[COLUMN];
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final long[] touched = new long[MAX_WRITES];
    private int touchCount, writes, reads;
    private int node = -1, base, next, groundColumn, checkColumn;
    private int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
    private boolean fixed, begun, approved;

    void node(int id) { node = id; }
    int y() { return base; }
    int cursor() { return begun ? next + 1 : 0; }

    void resume(int baseY, int cursor) {
        base = baseY;
        fixed = true;
        next = cursor > 0 ? cursor - 1 : 0;
        begun = approved = cursor > 0;
        groundColumn = checkColumn = 0;
    }

    static boolean resident(ServerLevel level, int type, int cx, int cz) {
        if (!CampaignProtection.cityLive(level) || !level.getServer().isSameThread()) return false;
        int r = NodeDesign.radius(type);
        for (int a = (cx - r) >> 4; a <= (cx + r) >> 4; a++)
            for (int b = (cz - 21) >> 4; b <= (cz + 21) >> 4; b++)
                if (level.getChunkSource().getChunkNow(a, b) == null) return false;
        return true;
    }

    /** No call to the synchronous whole-road rasterizer, even during a replan. */
    private static boolean roadsReady(ServerLevel l) {
        var roads = CampaignRoadData.get(l);
        for (int i = 0; i < roads.graphs.length; i++) {
            var graph = roads.graphs[i];
            if (graph != null && !graph.warmBlockMask(CampaignRoads.PARAMS, CampaignRoads.builder(i)::cachedLine, 64))
                return false;
        }
        return true;
    }

    /** -2 protected after starting, -1 rejected before any writes, 0 waiting, 1 advancing, 2 complete. */
    int step(ServerLevel l, int type, int cx, int cz) {
        long until = System.nanoTime() + Math.min(SLICE_NS, CampaignBudget.remaining());
        if (node < 0 || !resident(l, type, cx, cz) || !roadsReady(l)) return 0;
        NodeSiteShape shape = NodeSiteShape.get(type);
        if (next > shape.columns.length + shape.body.length) return reject();
        if (System.nanoTime() >= until) return 0;
        reads = writes = touchCount = 0;
        try {
            while (!fixed && groundColumn < shape.columns.length) {
                int col = shape.columns[groundColumn++];
                int x = cx + shape.x(col), z = cz + shape.z(col);
                if (reserved(l, x, z)) return reject();
                int ground = ground(l, x, z);
                if (ground == Integer.MIN_VALUE) return reject();
                low = Math.min(low, ground);
                high = Math.max(high, ground);
                if (high - low > MAX_SLOPE) return reject();
                if (reads > MAX_READS - COLUMN - 1 || System.nanoTime() >= until) return 1;
            }
            if (!fixed) {
                base = 1 + Math.floorDiv(low + high, 2);
                fixed = true;
            }
            if (base - BELOW < l.getMinBuildHeight() || base + shape.height >= l.getMaxBuildHeight()) return reject();

            // No terrain changes until the last column, including the highest and lowest
            // cuts, has been checked. Never treat an unloaded column as empty space.
            while (!approved && checkColumn < shape.columns.length) {
                int col = shape.columns[checkColumn++];
                if (inspect(l, shape, col, cx + shape.x(col), cz + shape.z(col)) < 0) return reject();
                if (reads > MAX_READS - COLUMN - 1 || System.nanoTime() >= until) return 1;
            }
            approved = true;
            // Each column is surveyed again immediately before the commit. Fill from a
            // real solid bearing layer, including under the perimeter of a sloping pad.
            while (next < shape.columns.length) {
                if (reads > MAX_READS - 2 * COLUMN - 1) return 1;
                int col = shape.columns[next], x = cx + shape.x(col), z = cz + shape.z(col);
                int count = inspect(l, shape, col, x, z);
                if (count < 0) return reject();
                if (writes + count > MAX_WRITES) return 1;
                // inspect collects top-down. Reverse only at commit to support every course.
                for (int i = count - 1; i >= 0; i--) {
                    pos.set(x, base + dy[i], z);
                    if (!put(l, before[i], after[i])) return reject();
                }
                next++;
                if (writes >= MAX_WRITES || System.nanoTime() >= until) return 1;
            }
            // The entire pad is now supported, including the interior voids. Place the
            // sparse superstructure in the designer's bottom-up order.
            while (next < shape.columns.length + shape.body.length) {
                if (writes >= MAX_WRITES || reads > MAX_READS - 2) return 1;
                int key = shape.body[next - shape.columns.length];
                int x = cx + shape.x(key), z = cz + shape.z(key);
                pos.set(x, base + shape.y(key), z);
                if (reserved(l, x, z)) return reject();
                BlockState old = read(l, pos), want = shape.states[key];
                // Any new solid on the cleared pad belongs to someone else.
                if (old != want && (!open(old) || !put(l, old, want))) return reject();
                next++;
                if (System.nanoTime() >= until) return 1;
            }
            return 2;
        } finally {
            for (int j = 0; j < touchCount; j++)
                CampaignFarPreparation.changed(l, (int)(touched[j] >> 32), (int)touched[j]);
        }
    }

    private int reject() {
        return begun ? -2 : -1;
    }

    private static boolean reserved(ServerLevel l, int x, int z) {
        // The caller's own NodeSites reservation must not lock its builder out.
        return !l.getWorldBorder().isWithinBounds(new BlockPos(x, 0, z))
                || TerrainRestoreSites.protectedColumn(l, x, z)
                || com.yourname.radaraddon.logistics.TerrainRestoreSites.reserved(l, x, z)
                || CampaignRoadQuery.isRoad(l, x, z) || CampaignRoadQuery.isPlanned(l, x, z);
    }

    private BlockState read(ServerLevel level, BlockPos at) {
        reads++;
        var c = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
        return c == null ? null : c.getBlockState(at);
    }

    private int ground(ServerLevel level, int x, int z) {
        LevelChunk c = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (c == null) return Integer.MIN_VALUE;
        int top = c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        reads++;
        boolean canopy = false;
        for (int y = top; y > top - 36 && y > level.getMinBuildHeight(); y--) {
            BlockState old = read(level, pos.set(x, y, z));
            if (unsafe(old)) break;
            if (soil(old)) return y;
            if (foliage(old)) canopy = true;
            if (!vegetation(old, canopy)) break;
        }
        return Integer.MIN_VALUE;
    }

    private int inspect(ServerLevel l, NodeSiteShape shape, int col, int x, int z) {
        if (reserved(l, x, z)) return -1;
        var chunk = l.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return -1;
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        reads++;
        if (top > base + ABOVE || top < base - BELOW) return -1;
        boolean canopy = false;
        int count = 0;
        for (int h = Math.max(0, top - base); h >= -BELOW; h--) {
            BlockState old = read(l, pos.set(x, base + h, z));
            if (unsafe(old)) return -1;
            BlockState model = shape.at(col, h);
            if (h <= -2 && soil(old) && !(old.getBlock() instanceof TerraceBlock)) return count;
            if (old == model) continue; // A restart can replay a partially finished column.
            if (foliage(old)) canopy = true;
            if (!soil(old) && !vegetation(old, canopy)) return -1;
            BlockState want = h < -1 ? Blocks.ANDESITE.defaultBlockState()
                    : h <= 0 ? model : Blocks.AIR.defaultBlockState();
            if (old == want || (old.isAir() && want.isAir())) continue;
            if (claimed(l, pos, old)) return -1;
            dy[count] = h;
            before[count] = old;
            after[count++] = want;
        }
        return -1;
    }

    private static boolean unsafe(BlockState state) {
        return state == null || state.hasBlockEntity() || !state.getFluidState().isEmpty();
    }

    private static boolean soil(BlockState s) {
        return s.getBlock() instanceof TerraceBlock || CampaignVillages.naturalGround(s)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE);
    }

    private static boolean foliage(BlockState s) {
        return s.is(BlockTags.LEAVES) && (!s.hasProperty(BlockStateProperties.PERSISTENT)
                || !s.getValue(BlockStateProperties.PERSISTENT));
    }

    private static boolean open(BlockState s) {
        return !unsafe(s) && (s.isAir() || s.is(Blocks.GRASS) || s.is(Blocks.FERN)
                || s.is(Blocks.TALL_GRASS) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH)
                || s.is(Blocks.FIRE) || s.is(Blocks.SNOW));
    }

    private static boolean vegetation(BlockState s, boolean canopy) {
        return open(s) || foliage(s) || s.is(BlockTags.FLOWERS)
                || canopy && s.is(BlockTags.LOGS) && CampaignNatural.treeName(s);
    }

    private static boolean claimed(ServerLevel level, BlockPos pos, BlockState old) {
        return CampaignVillages.owns(level, pos) || CampaignProtection.locked(level, pos)
                || CampaignRoads.placedByRoads(level, pos, old);
    }

    private boolean put(ServerLevel l, BlockState expected, BlockState want) {
        if (read(l, pos) != expected || claimed(l, pos, expected)) return false;
        BlockPos at = pos.immutable();
        CampaignScars.notePrior(l, node, at, expected);
        if (!l.setBlock(at, want, FLAGS)) return false;
        begun = true;
        writes++;
        CampaignScars.notePlaced(l, node, at, want);
        long key = ((long)(pos.getX() >> 4) << 32) | ((pos.getZ() >> 4) & 0xffffffffL);
        for (int j = 0; j < touchCount; j++) if (touched[j] == key) return true;
        touched[touchCount++] = key;
        return true;
    }

    static boolean destroyed(ServerLevel level, int type, int cx, int baseY, int cz) {
        if (!resident(level, type, cx, cz) || baseY < level.getMinBuildHeight()
                || baseY + NodeDesign.height(type) >= level.getMaxBuildHeight()) return false;
        NodeSiteShape shape = NodeSiteShape.get(type);
        return lost(level, shape, shape.cores, cx, baseY, cz) || lost(level, shape, shape.sample, cx, baseY, cz);
    }

    private static boolean lost(ServerLevel level, NodeSiteShape shape, int[] keys, int x, int y, int z) {
        int missing = 0;
        var pos = new BlockPos.MutableBlockPos();
        for (int key : keys) {
            int wx = x + shape.x(key), wz = z + shape.z(key);
            var c = level.getChunkSource().getChunkNow(wx >> 4, wz >> 4);
            if (c == null) return false;
            // Powered rods, connected rails, snow and weathering must not count as a hit.
            if (!c.getBlockState(pos.set(wx, y + shape.y(key), wz)).is(shape.states[key].getBlock())) missing++;
        }
        return keys.length != 0 && missing * 2 >= keys.length;
    }
}
