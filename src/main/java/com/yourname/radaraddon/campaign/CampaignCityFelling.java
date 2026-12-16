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

    private static final int COLUMNS_STAGE = 0, SCAN = 1, TRUNKS = 2, ROOTS = 3,
            DISTANCE = 4, ORPHANS = 5, CLEAR = 6, DONE = 7;
    private static final int SIDE = 16 + 2 * SPAN, MAX_WORK = 4096;
    private static final long SLICE_NS = 400_000L;
    private int stage, at;
    private final int[] low = new int[256];
    private int lowest = Integer.MAX_VALUE;
    private final int x0, z0;
    // No level, chunks or block state snapshots survive a slice. Unknown columns support their neighbours.
    private int[] tops;
    private int scanY, ylo, head, drain;
    private boolean scanning, held;
    private LongOpenHashSet logs, leaves, seen, detached;
    private it.unimi.dsi.fastutil.longs.LongIterator iter;
    private LongArrayList component, queue, list;
    private Long2IntOpenHashMap distance;

    /** The plan's lowest block in each column of the chunk (none: MAX_VALUE). */
    CampaignCityFelling(CampaignCityWork w, long chunk) {
        x0 = (ChunkPos.getX(chunk) << 4) - SPAN;
        z0 = (ChunkPos.getZ(chunk) << 4) - SPAN;
        java.util.Arrays.fill(low, Integer.MAX_VALUE);
        int[] ops = w.byChunk.get(chunk);
        if (ops != null)
            for (int k = 1; k < ops.length; k++) {
                int i = ops[k], col = ((w.ox[i] & 15) << 4) | (w.oz[i] & 15);
                if (w.soft != null && w.soft[i]) continue;
                low[col] = Math.min(low[col], w.oy[i]);
                lowest = Math.min(lowest, w.oy[i]);
            }
        if (lowest == Integer.MAX_VALUE) stage = DONE;
        else ylo = lowest - 1;
    }

    boolean done() { return stage == DONE; }

    /** Cap work even when every inspected cell is skipped. An unfinished column resumes at its next y. */
    int step(CampaignCityFellWorld world, CampaignCityWork w, CampaignRoadJournal j, long chunk, int budget, Set<Long> finished) {
        if (done() || budget <= 0 || !world.loaded(x0 + SPAN, z0 + SPAN)) return 0;
        int limit = Math.min(FELL, budget), felled = 0;
        long until = System.nanoTime() + SLICE_NS;
        if (stage == COLUMNS_STAGE) {
            int left = MAX_WORK;
            for (int n = 0; n < COLUMNS && at < 256; n++, at++) {
                if (low[at] == Integer.MAX_VALUE) continue;
                int x = x0 + SPAN + (at >> 4), z = z0 + SPAN + (at & 15), top = world.top(x, z);
                while (low[at] <= top) {
                    int y = low[at];
                    if (!world.mayHaveParts(x, y, z)) {
                        low[at] = (y | 15) + 1;
                    } else {
                        int stop = Math.min(y | 15, top);
                        for (; low[at] <= stop; low[at]++) {
                            int py = low[at];
                            BlockState s = world.get(x, py, z);
                            if (!s.isAir() && part(s) && !j.placed.containsKey(BlockPos.asLong(x, py, z)) && world.natural(x, py, z)) {
                                fell(world, j, x, py, z, s);
                                if (++felled >= limit) { low[at]++; return felled; }
                            }
                        }
                    }
                    if (--left == 0 || System.nanoTime() >= until) return felled;
                }
            }
            if (at >= 256) { stage = SCAN; at = 0; }
            return felled;
        }
        if (stage != CLEAR) {
            canopy(world, w, j, chunk, finished, until);
            return 0;
        }
        for (int n = 0; at < list.size() && felled < limit && n < MAX_WORK; n++) {
            if (n > 0 && (n & 15) == 0 && System.nanoTime() >= until) break;
            long p = list.getLong(at++);
            int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
            if (!world.loaded(x, z) || j.placed.containsKey(p) || !ours(w, chunk, finished, p)) continue;
            BlockState s = world.get(x, y, z);
            if ((leaf(s) || log(s)) && world.natural(x, y, z)) {
                fell(world, j, x, y, z, s);
                felled++;
            }
        }
        if (at >= list.size()) { stage = DONE; list = null; }
        return felled;
    }

    private static void fell(CampaignCityFellWorld world, CampaignRoadJournal j, int x, int y, int z, BlockState before) {
        j.note(new BlockPos(x, y, z), before, AIR);
        world.clear(x, y, z);
    }

    /** Bounded read-only scan, then incremental 26-connected trunk components and six-way leaf distance.
     * Iterated sets remain immutable after the scan. Mark unsupported trunks separately instead of
     * copying an entire dense forest to an array on the server thread. */
    private void canopy(CampaignCityFellWorld world, CampaignCityWork w, CampaignRoadJournal j,
                        long chunk, Set<Long> finished, long until) {
        if (tops == null) {
            tops = new int[SIDE * SIDE];
            logs = new LongOpenHashSet();
            leaves = new LongOpenHashSet();
            list = new LongArrayList();
        }
        for (int n = 0; n < MAX_WORK; n++) {
            if (n != 0 && (n & 31) == 0 && System.nanoTime() >= until) return;
            switch (stage) {
                case SCAN -> {
                    if (at == tops.length) {
                        if (logs.isEmpty() && leaves.isEmpty()) { stage = DONE; return; }
                        stage = TRUNKS; iter = logs.iterator();
                        seen = new LongOpenHashSet(); detached = new LongOpenHashSet();
                        component = new LongArrayList();
                        continue;
                    }
                    int x = x0 + at / SIDE, z = z0 + at % SIDE;
                    if (!scanning || n == 0) {
                        if (!world.loaded(x, z)) { tops[at++] = Integer.MIN_VALUE; scanning = false; continue; }
                        if (!scanning) { scanY = ylo; tops[at] = world.top(x, z); scanning = true; }
                    }
                    if (scanY > tops[at]) { at++; scanning = false; continue; }
                    int y = scanY++;
                    if ((y == ylo || (y & 15) == 0 || n == 0) && !world.mayHaveCanopy(x, y, z)) {
                        scanY = (y | 15) + 1;
                        continue;
                    }
                    BlockState s = world.get(x, y, z);
                    if (s.isAir()) continue;
                    boolean leaf = leaf(s);
                    if (!leaf && !log(s)) continue;
                    long key = BlockPos.asLong(x, y, z);
                    if (!j.placed.containsKey(key) && world.natural(x, y, z)) (leaf ? leaves : logs).add(key);
                }
                case TRUNKS -> {
                    if (head < component.size()) {
                        long p = component.getLong(head++);
                        int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
                        if (!held && (!world.loaded(x, z) || grounds(world, j, logs, tops, x0, z0, SIDE, ylo, x, y - 1, z))) held = true;
                        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                            if (dx == 0 && dy == 0 && dz == 0) continue;
                            int nx = x + dx, ny = y + dy, nz = z + dz;
                            if (unknown(tops, x0, z0, SIDE, ylo, nx, ny, nz)) { held = true; continue; }
                            long m = BlockPos.asLong(nx, ny, nz);
                            if (logs.contains(m) && seen.add(m)) component.add(m);
                        }
                    } else if (!held && drain < component.size()) {
                        long p = component.getLong(drain++);
                        detached.add(p);
                        if (ours(w, chunk, finished, p)) list.add(p);
                    } else if (iter.hasNext()) {
                        long start = iter.nextLong();
                        if (!seen.add(start)) continue;
                        component.clear(); component.add(start);
                        head = drain = 0; held = false;
                    } else {
                        component = null; seen = null;
                        distance = new Long2IntOpenHashMap(); queue = new LongArrayList();
                        stage = ROOTS; iter = leaves.iterator();
                    }
                }
                case ROOTS -> {
                    if (!iter.hasNext()) { stage = DISTANCE; head = 0; continue; }
                    long p = iter.nextLong();
                    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
                    for (int[] d : SIX) {
                        int nx = x+d[0], ny = y+d[1], nz = z+d[2];
                        long adj = BlockPos.asLong(nx, ny, nz);
                        if (unknown(tops, x0, z0, SIDE, ylo, nx, ny, nz) || (logs.contains(adj) && !detached.contains(adj))) {
                            distance.put(p, 1); queue.add(p); break;
                        }
                    }
                }
                case DISTANCE -> {
                    if (head == queue.size()) { stage = ORPHANS; iter = leaves.iterator(); continue; }
                    long p = queue.getLong(head++);
                    int dp = distance.get(p);
                    if (dp >= 6) continue;
                    int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
                    for (int[] d : SIX) {
                        long m = BlockPos.asLong(x + d[0], y + d[1], z + d[2]);
                        if (leaves.contains(m) && !distance.containsKey(m)) { distance.put(m, dp + 1); queue.add(m); }
                    }
                }
                case ORPHANS -> {
                    if (!iter.hasNext()) {
                        tops = null; logs = leaves = detached = null;
                        queue = null; iter = null; distance = null;
                        at = 0; stage = list.isEmpty() ? DONE : CLEAR;
                        return;
                    }
                    long p = iter.nextLong();
                    int x = BlockPos.getX(p), z = BlockPos.getZ(p);
                    if (x < x0 + SPAN - LEAF || x > x0 + SPAN + 15 + LEAF
                            || z < z0 + SPAN - LEAF || z > z0 + SPAN + 15 + LEAF || distance.containsKey(p)) continue;
                    if (ours(w, chunk, finished, p)) list.add(p);
                }
            }
        }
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
