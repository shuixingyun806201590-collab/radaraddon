package com.yourname.radaraddon.campaign;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/**
 * CITY-15 offline check of {@link CampaignCityFelling} (the game's code, on the real 1.20.1 blocks): a forest of oaks, a big oak
 * with a long branch, a 2x2 dark oak and a tree of persistent leaves; a town chunk built through it (a street cleared to 6 over
 * the ground, a house whose inside the plan clears, a house whose inside it leaves as it was, all written without telling the
 * neighbours, as the builder does), the next chunk's plan not written yet. Then the chunk's felling, step by step, and the gates:
 * no tree block over the plan's columns, no piece of log without ground and no leaf 7 or more from a log round the chunk, the trees
 * beyond untouched, the trees standing beside the street kept (only what overhangs the street goes), nothing of the unwritten
 * chunk's plan positions touched, every felled block journaled.
 * Usage: python tools/ai/city_felling_check.py
 */
public final class CityFellingCheck {
    static final Map<Long, BlockState> world = new HashMap<>();
    static final int MIN = -64, MAX = 96, GROUND = 63;
    static BlockState AIR;   // after the bootstrap
    static int checks, failed;

    static BlockState get(int x, int y, int z) { return world.getOrDefault(BlockPos.asLong(x, y, z), AIR); }
    static void set(int x, int y, int z, BlockState s) { if (s.isAir()) world.remove(BlockPos.asLong(x, y, z)); else world.put(BlockPos.asLong(x, y, z), s); }
    static void check(boolean ok, String what) { checks++; if (!ok) failed++; System.out.println((ok ? "  ok   " : "  FAIL ") + what); }

    /** The small world: loaded everywhere in [MIN, MAX). */
    static final class Fake implements CampaignCityFellWorld {
        int cleared;
        public boolean loaded(int x, int z) { return x >= MIN && x < MAX && z >= MIN && z < MAX; }
        public int top(int x, int z) { for (int y = 140; y > 0; y--) if (!get(x, y, z).isAir()) return y; return 0; }
        public BlockState get(int x, int y, int z) { return CityFellingCheck.get(x, y, z); }
        public boolean natural(int x, int y, int z) { return true; }
        public void clear(int x, int y, int z) { set(x, y, z, AIR); cleared++; }
    }

    static void leaves(int x, int y, int z, BlockState leaf) { if (get(x, y, z).isAir()) set(x, y, z, leaf); }

    /** A vanilla-like oak: trunk h, a 5x5 crown on the top two trunk layers and a 3x3 one over them. */
    static void oak(int x, int z, int h, BlockState log, BlockState leaf, Random r) {
        int top = GROUND + h;
        for (int y = GROUND + 1; y <= top; y++) set(x, y, z, log);
        for (int y = top - 2; y <= top + 1; y++) {
            int rad = y <= top - 1 ? 2 : 1;
            for (int dx = -rad; dx <= rad; dx++)
                for (int dz = -rad; dz <= rad; dz++) {
                    if (Math.abs(dx) == rad && Math.abs(dz) == rad && (y == top + 1 || r.nextBoolean())) continue;
                    leaves(x + dx, y, z + dz, leaf);
                }
        }
    }

    public static void main(String[] a) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        AIR = Blocks.AIR.defaultBlockState();
        BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), stone = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState oakLog = Blocks.OAK_LOG.defaultBlockState(), oakLeaf = Blocks.OAK_LEAVES.defaultBlockState();
        BlockState darkLog = Blocks.DARK_OAK_LOG.defaultBlockState(), darkLeaf = Blocks.DARK_OAK_LEAVES.defaultBlockState();
        BlockState kept = Blocks.BIRCH_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int x = MIN; x < MAX; x++) for (int z = MIN; z < MAX; z++) { set(x, GROUND, z, grass); set(x, GROUND - 1, z, dirt); set(x, GROUND - 2, z, dirt); }
        Random r = new Random(15);
        // the forest: an oak every 5-7 blocks
        List<int[]> trees = new ArrayList<>();
        for (int x = MIN + 3; x < MAX - 3; x += 5 + r.nextInt(3))
            for (int z = MIN + 3; z < MAX - 3; z += 5 + r.nextInt(3)) { oak(x, z, 5 + r.nextInt(3), oakLog, oakLeaf, r); trees.add(new int[]{x, z}); }
        // a big oak beside the street (no plan in its chunk) with a branch reaching over it, and one whose branch the street cuts
        for (int y = GROUND + 1; y <= GROUND + 10; y++) set(-3, y, 8, oakLog);
        for (int dx = 1; dx <= 6; dx++) set(-3 + dx, GROUND + 8, 8, oakLog.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X));
        for (int dx = -2; dx <= 2; dx++) for (int dy = 0; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) leaves(3 + dx, GROUND + 8 + dy, 8 + dz, oakLeaf);
        for (int dx = -2; dx <= 2; dx++) for (int dy = 0; dy <= 2; dy++) for (int dz = -2; dz <= 2; dz++) leaves(-3 + dx, GROUND + 10 + dy, 8 + dz, oakLeaf);
        // a 2x2 dark oak standing in the street
        for (int y = GROUND + 1; y <= GROUND + 9; y++) for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) set(9 + dx, y, 7 + dz, darkLog);
        for (int dz = 2; dz <= 4; dz++) set(10, GROUND + 8, 8 + dz, darkLog);   // a limb into the gap between street and yard (z 11)
        for (int dx = -3; dx <= 4; dx++) for (int dy = 7; dy <= 10; dy++) for (int dz = -3; dz <= 4; dz++) leaves(9 + dx, GROUND + dy, 7 + dz, darkLeaf);
        // persistent leaves round a trunk in the yard behind the house
        for (int y = GROUND + 1; y <= GROUND + 6; y++) set(5, y, 14, oakLog);
        for (int dx = -2; dx <= 2; dx++) for (int dy = 4; dy <= 7; dy++) for (int dz = -2; dz <= 2; dz++) leaves(5 + dx, GROUND + dy, 14 + dz, kept);
        // CITY-36: an oak on the land between the house and the street, where the plan's nature layer has a fern (a nature column:
        // written softly, felled round nothing)
        for (int y = GROUND + 1; y <= GROUND + 12; y++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) set(2 + dx, y, 5 + dz, AIR);
        oak(2, 5, 6, oakLog, oakLeaf, r);
        Map<Long, BlockState> before = new HashMap<>(world);

        // the plan: chunk 0,0 (street z 6..10 cleared to ground + 6, a house z 0..4 cleared inside, a house x 10..15 z 12..15 left as it
        // was inside, yard x 0..9 z 12..15 grass); chunk 1,0 the street goes on (not written yet)
        List<int[]> plan = new ArrayList<>();
        Map<Long, BlockState> planned = new HashMap<>();
        for (int cx = 0; cx <= 1; cx++)
            for (int lx = 0; lx < 16; lx++)
                for (int z = 0; z < 16; z++) {
                    int x = cx * 16 + lx;
                    if (cx == 1 && (z < 6 || z > 10)) continue;
                    if (z >= 6 && z <= 10) { plan.add(new int[]{x, GROUND, z}); planned.put(BlockPos.asLong(x, GROUND, z), stone); for (int y = GROUND + 1; y <= GROUND + 6; y++) { plan.add(new int[]{x, y, z}); planned.put(BlockPos.asLong(x, y, z), AIR); } }
                    else if (z <= 4) {
                        boolean wall = lx == 0 || lx == 15 || z == 0 || z == 4;
                        for (int y = GROUND; y <= GROUND + 9; y++) { plan.add(new int[]{x, y, z}); planned.put(BlockPos.asLong(x, y, z), y == GROUND || y == GROUND + 9 || wall ? stone : AIR); }
                    } else if (z >= 12 && lx >= 10) {
                        boolean wall = lx == 10 || lx == 15 || z == 12 || z == 15;
                        for (int y = GROUND; y <= GROUND + 9; y++) if (y == GROUND || y == GROUND + 9 || wall) { plan.add(new int[]{x, y, z}); planned.put(BlockPos.asLong(x, y, z), stone); }
                    } else if (z >= 12) { plan.add(new int[]{x, GROUND, z}); planned.put(BlockPos.asLong(x, GROUND, z), grass); }
                }
        plan.add(new int[]{2, GROUND + 1, 5});
        long fernAt = BlockPos.asLong(2, GROUND + 1, 5);
        planned.put(fernAt, Blocks.FERN.defaultBlockState());
        CampaignCityWork w = new CampaignCityWork();
        w.soft = new boolean[plan.size()];
        w.soft[plan.size() - 1] = true;
        w.ox = new int[plan.size()]; w.oy = new int[plan.size()]; w.oz = new int[plan.size()];
        Map<Long, List<Integer>> by = new HashMap<>();
        for (int i = 0; i < plan.size(); i++) { int[] p = plan.get(i); w.ox[i] = p[0]; w.oy[i] = p[1]; w.oz[i] = p[2]; by.computeIfAbsent(ChunkPos.asLong(p[0] >> 4, p[2] >> 4), k -> new ArrayList<>()).add(i); }
        for (Map.Entry<Long, List<Integer>> e : by.entrySet()) { int[] l = new int[e.getValue().size() + 1]; for (int q = 0; q < e.getValue().size(); q++) l[q + 1] = e.getValue().get(q); w.byChunk.put(e.getKey(), l); }
        // the builder writes chunk 0,0 (no neighbour told), journaled
        CampaignRoadJournal j = new CampaignRoadJournal();
        long c0 = ChunkPos.asLong(0, 0), c1 = ChunkPos.asLong(1, 0);
        for (int i = 0; i < plan.size(); i++) {
            if ((w.ox[i] >> 4) != 0 || w.soft[i]) continue;          // a nature block does not go into the oak's trunk (CampaignCityWork.takes)
            long k = BlockPos.asLong(w.ox[i], w.oy[i], w.oz[i]);
            j.note(BlockPos.of(k), get(w.ox[i], w.oy[i], w.oz[i]), planned.get(k));
            set(w.ox[i], w.oy[i], w.oz[i], planned.get(k));
        }
        int floatingBefore = floating(j, planned, c1).size(), orphansBefore = orphans(j, planned, c1).size();
        // the felling
        Fake f = new Fake();
        CampaignCityFelling fell = new CampaignCityFelling(w, c0);
        int steps = 0, felled = 0;
        while (!fell.done() && steps < 1000) { felled += fell.step(f, w, j, c0, 400, Set.of()); steps++; }
        System.out.printf("felled %d blocks in %d steps; before: %d log pieces without ground, %d orphan leaves round the chunk%n", felled, steps, floatingBefore, orphansBefore);
        check(fell.done(), "the felling finishes");
        check(floatingBefore > 0 && orphansBefore > 0, "the scene has trees left hanging before the felling (" + floatingBefore + " logs, " + orphansBefore + " leaves)");
        // no tree block over the plan's columns of the chunk
        int over = 0;
        Set<Long> cols = new HashSet<>();
        for (long k : planned.keySet()) if (k != fernAt) cols.add(ChunkPos.asLong(BlockPos.getX(k), BlockPos.getZ(k)));   // (x, z) of each plan column (not the nature one)
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) for (int y = GROUND; y < 140; y++) { BlockState s = get(x, y, z); if (cols.contains(ChunkPos.asLong(x, z)) && CampaignCityFelling.part(s) && !planned.containsKey(BlockPos.asLong(x, y, z))) over++; }
        check(over == 0, "no tree block over the plan's columns (" + over + ")");
        List<Long> fl = floating(j, planned, c1), orph = orphans(j, planned, c1);
        check(fl.isEmpty(), "no piece of log without ground round the chunk (" + fl.size() + (fl.isEmpty() ? "" : " e.g. " + BlockPos.of(fl.get(0))) + ")");
        check(orph.isEmpty(), "no leaf 7 or more from a log round the chunk (" + orph.size() + (orph.isEmpty() ? "" : " e.g. " + BlockPos.of(orph.get(0))) + ")");
        // the trees beyond the look-round untouched, the big oak's trunk kept (its branch over the street goes)
        int changed = 0;
        for (Map.Entry<Long, BlockState> e : before.entrySet()) {
            BlockPos p = BlockPos.of(e.getKey());
            if (p.getX() >= -CampaignCityFelling.SPAN && p.getX() < 16 + CampaignCityFelling.SPAN && p.getZ() >= -CampaignCityFelling.SPAN && p.getZ() < 16 + CampaignCityFelling.SPAN) continue;
            if (get(p.getX(), p.getY(), p.getZ()) != e.getValue()) changed++;
        }
        check(changed == 0, "trees beyond the look-round untouched (" + changed + ")");
        int trunk = 0;
        for (int y = GROUND + 1; y <= GROUND + 10; y++) if (get(-3, y, 8) == oakLog) trunk++;
        check(trunk == 10, "the big oak beside the street stands (" + trunk + "/10 trunk blocks)");
        check(get(-1, GROUND + 8, 8).getBlock() == Blocks.OAK_LOG && get(0, GROUND + 8, 8).isAir(), "its branch is cut where it reaches over the town's columns");
        int nature = 0;
        for (int y = GROUND + 1; y <= GROUND + 6; y++) if (get(2, y, 5) == oakLog) nature++;
        check(nature == 6, "CITY-36: the oak on a nature column of the plan stands (" + nature + "/6 trunk blocks)");
        // the unwritten chunk's plan positions untouched
        int touched = 0;
        for (int i = 0; i < plan.size(); i++) if ((w.ox[i] >> 4) == 1 && get(w.ox[i], w.oy[i], w.oz[i]) != before.getOrDefault(BlockPos.asLong(w.ox[i], w.oy[i], w.oz[i]), AIR)) touched++;
        check(touched == 0, "the next chunk's plan positions wait for its plan (" + touched + ")");
        check(f.cleared == felled && felled > 0, "every felled block cleared once and journaled (" + f.cleared + " / " + felled + ")");
        System.out.println(failed == 0 ? "PASS checks=" + checks : "FAIL checks=" + checks + " failed=" + failed);
        System.exit(failed == 0 ? 0 : 1);
    }

    static boolean natural(CampaignRoadJournal j, long k) { return !j.placed.containsKey(k); }

    static boolean round(long k, long c1) {
        BlockPos p = BlockPos.of(k);
        int l = CampaignCityFelling.LEAF;
        return p.getX() >= -l && p.getX() < 16 + l && p.getZ() >= -l && p.getZ() < 16 + l && ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4) != c1;
    }

    /** Natural logs round the chunk whose 26-connected piece has no block on solid, non-tree, non-plan ground. */
    static List<Long> floating(CampaignRoadJournal j, Map<Long, BlockState> planned, long c1) {
        Set<Long> logs = new HashSet<>();
        for (Map.Entry<Long, BlockState> e : world.entrySet()) if (CampaignCityFelling.log(e.getValue()) && natural(j, e.getKey())) logs.add(e.getKey());
        List<Long> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (long s : logs) {
            if (!seen.add(s)) continue;
            List<Long> comp = new ArrayList<>(List.of(s));
            boolean held = false;
            for (int h = 0; h < comp.size(); h++) {
                BlockPos p = BlockPos.of(comp.get(h));
                long below = BlockPos.asLong(p.getX(), p.getY() - 1, p.getZ());
                BlockState b = get(p.getX(), p.getY() - 1, p.getZ());
                if (!logs.contains(below) && !b.isAir() && !CampaignCityFelling.part(b) && natural(j, below)) held = true;
                for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                    long m = BlockPos.asLong(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                    if (logs.contains(m) && seen.add(m)) comp.add(m);
                }
            }
            if (!held) for (long k : comp) if (round(k, c1)) out.add(k);
        }
        return out;
    }

    /** Natural leaves round the chunk 7 or more (through leaves) from every natural log. */
    static List<Long> orphans(CampaignRoadJournal j, Map<Long, BlockState> planned, long c1) {
        Map<Long, Integer> dist = new HashMap<>();
        ArrayDeque<Long> q = new ArrayDeque<>();
        int[][] six = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (Map.Entry<Long, BlockState> e : world.entrySet()) {
            if (!CampaignCityFelling.leaf(e.getValue()) || !natural(j, e.getKey())) continue;
            BlockPos p = BlockPos.of(e.getKey());
            for (int[] d : six) { long m = BlockPos.asLong(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]); if (CampaignCityFelling.log(get(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2])) && natural(j, m)) { dist.put(e.getKey(), 1); q.add(e.getKey()); break; } }
        }
        while (!q.isEmpty()) {
            long k = q.poll();
            int dk = dist.get(k);
            if (dk >= 6) continue;
            BlockPos p = BlockPos.of(k);
            for (int[] d : six) {
                long m = BlockPos.asLong(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]);
                if (!dist.containsKey(m) && CampaignCityFelling.leaf(get(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2])) && natural(j, m)) { dist.put(m, dk + 1); q.add(m); }
            }
        }
        List<Long> out = new ArrayList<>();
        for (Map.Entry<Long, BlockState> e : world.entrySet()) if (CampaignCityFelling.leaf(e.getValue()) && natural(j, e.getKey()) && !dist.containsKey(e.getKey()) && round(e.getKey(), c1)) out.add(e.getKey());
        return out;
    }
}
