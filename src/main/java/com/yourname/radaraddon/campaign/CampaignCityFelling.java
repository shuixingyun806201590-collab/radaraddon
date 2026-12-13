package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;

/**
 * CITY-15 (user 11-03, screenshots: "城市如果原来是个树林的话原本的树木会清扫不干净 会有在空中的树木在街道上悬空7格高左右"; leaves
 * stuck to a tower's face): the plan clears the air over a street only up to 6 above the ground and writes its blocks without
 * telling their neighbours, so a tree standing where the town goes lost its trunk's foot and kept its crown in the air, and a
 * crown leaning over a roof or a wall stayed where it was. Once a chunk's plan blocks are written, the town's trees go with it:
 * <ol>
 * <li>every tree block over the plan's columns of the chunk, from the plan's lowest block in the column to the top of the column
 *     (logs, stems, leaves - persistent ones too: the user, 11-03, nobody built here before the town - vines, bamboo, cocoa, bee
 *     nests), a few columns a call;</li>
 * <li>then, once, round the chunk: each piece of trunk or branch left without ground under it (a branch of a felled tree, a trunk
 *     standing on a roof) and every leaf with no log left within 6 leaves of it (vanilla's leaf distance, worked out at once: no
 *     waiting for decay, no saplings and sticks on the street) is listed;</li>
 * <li>and felled, a few a call.</li>
 * </ol>
 * Only natural blocks: the plan's own (journaled) are never touched, a campaign village's or a protected component's blocks stay,
 * and a block in a chunk whose plan blocks are not written yet waits for that chunk (its plan may want the position; the journal
 * writes a position once). Felled blocks are journaled ({@code /campaign cities undo} puts them back) and cleared telling their
 * neighbours, so vines and fruit on them drop and canopy beyond the look-round decays as in vanilla. Where nothing is known (a chunk
 * not loaded, below the plan's lowest block, beyond the look-round) a tree counts as standing. Not saved: after a restart an
 * unfinished chunk is looked at again (what was felled is air and journaled, so nothing is done twice). Server thread only.
 */
final class CampaignCityFelling {
    /** Columns of the plan looked through per call; blocks felled per call at most (besides the builder's budget). */
    static final int COLUMNS = 32, FELL = 128;
    /** How far round the chunk the canopy is looked at; leaves are decided only LEAF columns round it (each needs 6 beyond it known). */
    static final int SPAN = 13, LEAF = SPAN - 7;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int[][] SIX = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** 0 the plan's columns, 1 the canopy worked out, 2 felling the list, 3 done. */
    private int stage, at;
    private final int[] low = new int[256];
    private int lowest = Integer.MAX_VALUE;
    private long[] list = new long[0];

    /** The plan's lowest block in each column of the chunk (none: MAX_VALUE). */
    CampaignCityFelling(CampaignCityWork w, long chunk) {
        java.util.Arrays.fill(low, Integer.MAX_VALUE);
        int[] ops = w.byChunk.get(chunk);
        if (ops != null)
            for (int k = 1; k < ops.length; k++) {
                int i = ops[k], col = ((w.ox[i] & 15) << 4) | (w.oz[i] & 15);
                if (w.soft != null && w.soft[i]) continue;          // CITY-36: the land round the town keeps its trees
                low[col] = Math.min(low[col], w.oy[i]);
                lowest = Math.min(lowest, w.oy[i]);
            }
        if (lowest == Integer.MAX_VALUE) stage = 3;
    }

    boolean done() {
        return stage >= 3;
    }

    /** One step; returns blocks felled. */
    int step(CampaignCityFellWorld world, CampaignCityWork w, CampaignRoadJournal j, long chunk, int budget, Set<Long> finished) {
        int cx = ChunkPos.getX(chunk), cz = ChunkPos.getZ(chunk), felled = 0;
        if (!world.loaded(cx << 4, cz << 4)) return 0;
        if (stage == 0) {
            for (int n = 0; n < COLUMNS && at < 256 && felled < budget; n++, at++) {
                if (low[at] == Integer.MAX_VALUE) continue;
                int x = (cx << 4) | (at >> 4), z = (cz << 4) | (at & 15), top = world.top(x, z);
                for (int y = low[at]; y <= top; y++)
                    if (part(world.get(x, y, z)) && !j.placed.containsKey(BlockPos.asLong(x, y, z)) && world.natural(x, y, z)) felled += fell(world, j, x, y, z);
            }
            if (at >= 256) { stage = 1; at = 0; }
            return felled;
        }
        if (stage == 1) {
            list = canopy(world, w, j, chunk, finished);
            stage = 2; at = 0;
            return 0;
        }
        for (; at < list.length && felled < budget && felled < FELL; at++) {
            long p = list[at];
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            if (world.loaded(x, z) && part(world.get(x, y, z)) && !j.placed.containsKey(p)) felled += fell(world, j, x, y, z);
        }
        if (at >= list.length) { stage = 3; list = new long[0]; }
        return felled;
    }

    private static int fell(CampaignCityFellWorld world, CampaignRoadJournal j, int x, int y, int z) {
        j.note(new BlockPos(x, y, z), world.get(x, y, z), AIR);
        world.clear(x, y, z);
        return 1;
    }

    /**
     * Round the chunk (SPAN columns), from the plan's lowest block up: the logs and leaves that are not the plan's; the log pieces
     * among them with no ground under any of their blocks (26-connected; touching the unknown counts as ground); then, with those
     * gone, vanilla's leaf distance from the logs left (6-connected through leaves; the unknown next to a leaf counts as a log):
     * leaves 7 or more from every log, within LEAF columns of the chunk, are orphans. Returns the positions to fell, logs first,
     * in chunks whose plan is written (or that have none).
     */
    long[] canopy(CampaignCityFellWorld world, CampaignCityWork w, CampaignRoadJournal j, long chunk, Set<Long> finished) {
        int cx = ChunkPos.getX(chunk), cz = ChunkPos.getZ(chunk), x0 = (cx << 4) - SPAN, z0 = (cz << 4) - SPAN, n = 16 + 2 * SPAN, ylo = lowest - 1;
        int[] tops = new int[n * n];
        LongOpenHashSet logs = new LongOpenHashSet(), leaves = new LongOpenHashSet();
        for (int i = 0; i < n; i++)
            for (int k = 0; k < n; k++) {
                int x = x0 + i, z = z0 + k;
                if (!world.loaded(x, z)) { tops[i * n + k] = Integer.MIN_VALUE; continue; }   // unknown
                int top = tops[i * n + k] = world.top(x, z);
                for (int y = ylo; y <= top; y++) {
                    if ((y == ylo || (y & 15) == 0) && !world.mayHaveCanopy(x, y, z)) {
                        y |= 15;
                        continue;
                    }
                    BlockState s = world.get(x, y, z);
                    if (s.isAir()) continue;
                    boolean leaf = leaf(s);
                    if (!leaf && !log(s)) continue;
                    long key = BlockPos.asLong(x, y, z);
                    if (j.placed.containsKey(key) || !world.natural(x, y, z)) continue;   // the plan's own, a village's, a protected one
                    (leaf ? leaves : logs).add(key);
                }
            }
        LongArrayList out = new LongArrayList();
        // log pieces without ground
        LongOpenHashSet seen = new LongOpenHashSet();
        LongArrayList comp = new LongArrayList();
        for (long start : logs.toLongArray()) {
            if (!seen.add(start)) continue;
            comp.clear();
            comp.add(start);
            boolean held = false;
            for (int h = 0; h < comp.size(); h++) {
                long p = comp.getLong(h);
                int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
                if (!held && grounds(world, j, logs, tops, x0, z0, n, ylo, x, y - 1, z)) held = true;
                for (int dx = -1; dx <= 1; dx++)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            int nx = x + dx, ny = y + dy, nz = z + dz;
                            if (unknown(tops, x0, z0, n, ylo, nx, ny, nz)) { held = true; continue; }
                            long m = BlockPos.asLong(nx, ny, nz);
                            if (logs.contains(m) && seen.add(m)) comp.add(m);
                        }
            }
            if (held) continue;
            for (int h = 0; h < comp.size(); h++) { long p = comp.getLong(h); logs.remove(p); if (ours(w, chunk, finished, p)) out.add(p); }
        }
        // leaves: distance to the logs left (vanilla counts 1 next to a log, decays at 7)
        Long2IntOpenHashMap dist = new Long2IntOpenHashMap();
        LongArrayList queue = new LongArrayList();
        for (long p : leaves) {
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            for (int[] d : SIX)
                if (unknown(tops, x0, z0, n, ylo, x + d[0], y + d[1], z + d[2]) || logs.contains(BlockPos.asLong(x + d[0], y + d[1], z + d[2]))) { dist.put(p, 1); queue.add(p); break; }
        }
        for (int h = 0; h < queue.size(); h++) {
            long p = queue.getLong(h);
            int dp = dist.get(p);
            if (dp >= 6) continue;
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            for (int[] d : SIX) {
                long m = BlockPos.asLong(x + d[0], y + d[1], z + d[2]);
                if (leaves.contains(m) && !dist.containsKey(m)) { dist.put(m, dp + 1); queue.add(m); }
            }
        }
        int ax = (cx << 4) - LEAF, az = (cz << 4) - LEAF, bx = (cx << 4) + 15 + LEAF, bz = (cz << 4) + 15 + LEAF;
        for (long p : leaves) {
            int x = BlockPos.getX(p), z = BlockPos.getZ(p);
            if (x < ax || x > bx || z < az || z > bz || dist.containsKey(p)) continue;
            if (ours(w, chunk, finished, p)) out.add(p);
        }
        return out.toLongArray();
    }

    /** Outside what was looked at: beyond the span, in a chunk not loaded, or below the plan's lowest block. */
    private static boolean unknown(int[] tops, int x0, int z0, int n, int ylo, int x, int y, int z) {
        int i = x - x0, k = z - z0;
        return i < 0 || k < 0 || i >= n || k >= n || tops[i * n + k] == Integer.MIN_VALUE || y < ylo;
    }

    /** The block under a log holds it: solid ground that is not a tree and not the plan's (a roof does not), or the unknown. */
    private static boolean grounds(CampaignCityFellWorld world, CampaignRoadJournal j, LongOpenHashSet logs, int[] tops, int x0, int z0, int n, int ylo, int x, int y, int z) {
        if (unknown(tops, x0, z0, n, ylo, x, y, z)) return true;
        long key = BlockPos.asLong(x, y, z);
        if (logs.contains(key) || j.placed.containsKey(key)) return false;
        BlockState b = world.get(x, y, z);
        if (log(b)) return true;                          // a trunk going on below that is not ours to fell: standing
        return !b.isAir() && !leaf(b) && !b.canBeReplaced() && b.getFluidState().isEmpty();
    }

    /** May be felled now: in this chunk, a chunk already built, or a chunk the plan does not touch. */
    private static boolean ours(CampaignCityWork w, long chunk, Set<Long> finished, long p) {
        long c = ChunkPos.asLong(BlockPos.getX(p) >> 4, BlockPos.getZ(p) >> 4);
        return c == chunk || finished.contains(c) || !w.byChunk.containsKey(c);
    }

    static boolean leaf(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.getBlock() instanceof LeavesBlock;
    }

    /** Logs and stems, modded branches and rooty soil by name. */
    static boolean log(BlockState s) {
        return s.is(BlockTags.LOGS) || (!leaf(s) && CampaignRoadGround.treeName(s));
    }

    /** Any part of a tree the town takes down: logs, leaves, vines, bamboo, cocoa, a bee nest. */
    static boolean part(BlockState s) {
        return log(s) || leaf(s) || s.is(Blocks.VINE) || s.is(Blocks.BAMBOO) || s.is(Blocks.COCOA) || s.is(Blocks.BEE_NEST);
    }
}
