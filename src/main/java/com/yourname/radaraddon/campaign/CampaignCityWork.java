package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.worldgen.continent.TerraceBlock;
import com.yourname.radaraddon.worldgen.continent.TerracePalette;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.road.RoadGroundProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntFunction;

/**
 * CITY-3: one zone's city work on the server thread (top-level: it lives on the tick path). Not saved: preparation starts over
 * after a restart, a building city re-plans from its saved snapshot and {@link #write} finds what is already built (same state:
 * kept, not written again).
 */
final class CampaignCityWork {
    CompoundTag chart;
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    /** 0 idle, 1 leasing, 2 snapshot, 3 planning, 4 verifying, 5 building. */
    int phase;
    /** Optional FarMesh preparation: exact same plan, but one bounded non-ticking chunk at a time. */
    CampaignCityFarWork far;
    /** Nearby cities also finish deferred neighbour-dependent shapes before becoming BUILT; this cursor never requests chunks. */
    CampaignCityFarWork localShapes;
    CityHeights heights;
    int snapX, attempts, verifyAt;
    boolean blockedSome, requested;
    long since;
    /** CITY-21: the band of chunk columns borrowed now (snapshot and verify go one band at a time), whether all its chunks are in. */
    int band;
    boolean loaded;
    /** CITY-21: the plan's block indices in band order for the verify, and where each band's begin (one more entry at the end). */
    int[] vorder, vstart;
    CompletableFuture<Index> future;
    /** CITY-31: a town's own way in being worked out on the planner's thread (a town sited before CITY-31, no road to it). */
    CompletableFuture<int[]> entry;
    CityPlan plan;
    /** The plan's blocks, and per chunk {next, op indices bottom up}. */
    int[] ox, oy, oz, oid;
    /**
     * CITY-36: the plan's nature blocks (a column of CityPlan#nature): written softly ({@link #takes}) and felled round nothing; the
     * columns where one was left out (a stem goes on up only on what it stands on). Not saved: a restart looks again.
     */
    boolean[] soft;
    final it.unimi.dsi.fastutil.longs.LongOpenHashSet softLeft = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
    Map<Long, int[]> byChunk = new HashMap<>();
    /** Chunks in build order (nearest a player first), refreshed every few seconds, not every tick. */
    List<Long> order = new ArrayList<>();
    long orderedAt = Long.MIN_VALUE;
    final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    /** CITY-4 economy review M1: where the plan puts a Create / CBC block (palette id outside minecraft:), as BlockPos longs. The
     *  builder hands them to {@link CampaignCityData} (saved), and {@link CampaignProtection} locks them while the city stands. */
    long[] fixtures = new long[0];
    /** CITY-28: the plan's track curves (CityPlan#railCurves) not written into their end blocks yet (not saved: a restart writes
     *  again what is missing, a curve already there is kept). */
    final java.util.Set<Integer> curvesDone = new java.util.HashSet<>();
    int pendingCurve = -1, curveCursor;

    boolean attach(ServerLevel l, int index, double[] curve) {
        if (CampaignRailBlocks.curve(l,curve)) return true;
        // A blocked optional goods siding must not prevent an entire city from finishing.
        if (plan.radius > 0) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign city: obstructed siding at {},{},{}",curve[0],curve[1],curve[2]);
            return true;
        }
        pendingCurve = index;
        curveCursor = (index + 1) % plan.railCurves.size();
        return false;
    }

    /**
     * CITY-28: each of the plan's curves whose two end blocks' chunks are finished and loaded goes into their block entities
     * ({@link CampaignRailBlocks#curve}). Returns the curves still to write.
     */
    int curves(ServerLevel l, java.util.Set<Long> finished) {
        int left = 0;
        for (int i = 0; i < plan.railCurves.size(); i++) {
            if (curvesDone.contains(i)) continue;
            double[] c = plan.railCurves.get(i);
            long ca = ChunkPos.asLong((int) Math.floor(c[0]) >> 4, (int) Math.floor(c[2]) >> 4), cb = ChunkPos.asLong((int) Math.floor(c[3]) >> 4, (int) Math.floor(c[5]) >> 4);
            boolean ready = (finished.contains(ca) || !byChunk.containsKey(ca)) && (finished.contains(cb) || !byChunk.containsKey(cb))
                    && l.getChunkSource().getChunkNow(ChunkPos.getX(ca), ChunkPos.getZ(ca)) != null && l.getChunkSource().getChunkNow(ChunkPos.getX(cb), ChunkPos.getZ(cb)) != null;
            if (ready && attach(l, i, c)) {
                curvesDone.add(i);
                CampaignFarPreparation.changed(l, ChunkPos.getX(ca), ChunkPos.getZ(ca));
                CampaignFarPreparation.changed(l, ChunkPos.getX(cb), ChunkPos.getZ(cb));
            }
            else left++;
        }
        return left;
    }

    /** CITY-15: the trees each chunk takes down once its plan blocks are in (not saved: a restart looks again). */
    final Map<Long, CampaignCityFelling> felling = new HashMap<>();
    /** Actual water scenery is made safe before this chunk plants trees or places its first ornament. */
    private CampaignCityPonds ponds = new CampaignCityPonds();
    /** Set only by the bounded remote write path; ordinary nearby work does not acquire pond dependency tickets. */
    boolean remoteWriting;

    CampaignCityPondStep resumePendingPond(ServerLevel level, CampaignRoadJournal journal, RoadGroundProbe ground, int budget) {
        return ponds.resumePending(level, journal, ground, this, budget);
    }

    void releasePondDependencies() { ponds.releaseDependencies(); remoteWriting = false; }
    void clearPondWork() { releasePondDependencies(); ponds = new CampaignCityPonds(); }

    /** Takes the plan apart: arrays of its blocks, grouped by chunk, each chunk from the bottom up (foundations before roofs). */
    /** Private planner result. Never publish a partially populated index to the tick thread. */
    static final class Index {
        final CityPlan plan;
        CompoundTag chart;
        final int[] ox, oy, oz, oid;
        final boolean[] soft;
        final long[] fixtures;
        final Map<Long, int[]> byChunk = new HashMap<>();
        Index(CityPlan p) {
            plan = p;
            int n = p.size();
            CityPlan.checkpoint();
            ox = new int[n]; oy = new int[n];
            CityPlan.checkpoint();
            oz = new int[n]; oid = new int[n];
            p.copyIndex(ox, oy, oz, oid);
            soft = new boolean[n];
            if (!p.nature.isEmpty()) {
                for (int i = 0; i < n; i++) {
                    if ((i & 16383) == 0) CityPlan.checkpoint();
                    soft[i] = p.natureAt(ox[i], oz[i]);
                }
            }
            boolean[] mod = new boolean[p.palette.size()];
            int nf = 0;
            for (int i = 0; i < mod.length; i++) mod[i] = !p.palette.get(i).startsWith("minecraft:");
            for (int i = 0; i < n; i++) if (mod[oid[i]]) nf++;
            CityPlan.checkpoint();
            fixtures = new long[nf];
            for (int i = 0, f = 0; i < n; i++) if (mod[oid[i]]) fixtures[f++] = BlockPos.asLong(ox[i], oy[i], oz[i]);
            // Stable counting sort per chunk. Avoid one boxed index per planned block.
            CityPlan.checkpoint();
            var counts = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
            for (int i = 0; i < n; i++) counts.addTo(ChunkPos.asLong(ox[i] >> 4, oz[i] >> 4), 1);
            var groups = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<int[]>();
            for (var e : counts.long2IntEntrySet()) {
                if ((groups.size() & 63) == 0) CityPlan.checkpoint();
                int[] list = new int[e.getIntValue() + 1];
                groups.put(e.getLongKey(), list);
                byChunk.put(e.getLongKey(), list);
            }
            for (int i = 0; i < n; i++) {
                if ((i & 16383) == 0) CityPlan.checkpoint();
                int[] list = groups.get(ChunkPos.asLong(ox[i] >> 4, oz[i] >> 4));
                list[++list[0]] = i;
            }
            int[] tmp = new int[0];
            int sorted = 0;
            for (int[] list : groups.values()) {
                if ((sorted++ & 63) == 0) CityPlan.checkpoint();
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                for (int i = 1; i < list.length; i++) {
                    low = Math.min(low, oy[list[i]]); high = Math.max(high, oy[list[i]]);
                }
                int[] next = new int[high - low + 1];
                for (int i = 1; i < list.length; i++) next[oy[list[i]] - low]++;
                int at = 1;
                for (int i = 0; i < next.length; i++) { int length = next[i]; next[i] = at; at += length; }
                if (tmp.length < list.length) tmp = new int[list.length];
                for (int i = 1; i < list.length; i++) tmp[next[oy[list[i]] - low]++] = list[i];
                System.arraycopy(tmp, 1, list, 1, list.length - 1);
                list[0] = 0;
            }
        }
    }

    void unpack(CityPlan p) { install(new Index(p)); }
    private BlockState[] paletteStates;
    BlockState state(int index) {
        BlockState ready = paletteStates[index];
        if (ready == null) paletteStates[index] = ready = CampaignCityBuild.state(plan.palette.get(index));
        return ready;
    }
    boolean inlineCheck;
    private long checking=Long.MIN_VALUE;
    private int checkAt;
    private final java.util.Set<Long> checkedChunks=new java.util.HashSet<>();
    private final java.util.Set<Long> keepColumns=new java.util.HashSet<>();

    boolean checkChunk(ServerLevel level, CampaignRoadGround ground, long key){
        if(checkedChunks.contains(key))return true;
        var chunk=ground.cityChunk(key);
        if(chunk==null)return false;
        int[] ops=byChunk.get(key);
        if(checking!=key){checking=key;checkAt=1;}
        long start=System.nanoTime();
        while(checkAt<ops.length){
            int i=ops[checkAt++];
            pos.set(ox[i],oy[i],oz[i]);
            if(ground.cityKeep(chunk,pos,chunk.getBlockState(pos)))keepColumns.add(CityPlan.cell(ox[i],oz[i]));
            if((checkAt&63)==0 && (System.nanoTime()-start>=1_000_000L ||
                    remoteWriting && !CampaignConstruction.cityWork(level)))return false;
        }
        checkedChunks.add(key);
        return true;
    }

    boolean finishing;
    int finalHouses, finalBlocks;

    // Only the coordinate arrays, chunk index and station are needed for final shapes.
    // Never expose this metadata as a complete plan through planOf().
    void beginShapes() {
        if (finishing) return;
        finalHouses = plan.houses.size();
        finalBlocks = plan.size();
        CityPlan summary = new CityPlan(plan.cx, plan.cz, plan.radius);
        summary.name = plan.name;
        summary.kind = plan.kind;
        summary.province = plan.province;
        summary.station = plan.station;
        summary.railCurves.addAll(plan.railCurves);
        plan = summary;
        oid = null; soft = null; paletteStates = null;
        vorder = null; vstart = null;
        felling.clear(); softLeft.clear(); order.clear();
        checkedChunks.clear(); keepColumns.clear();
        finishing = true;
    }

    // A rejected virtual run only contributes blocked columns to the next
    // attempt. Drop its block arrays before the worker allocates another plan.
    // Never clear the terrain snapshot, journals or saved construction cursors here.
    void discardIndex() {
        plan = null;
        chart = null;
        ox = oy = oz = oid = null;
        soft = null;
        paletteStates = null;
        vorder = vstart = null;
        fixtures = new long[0];
        byChunk.clear();
        order.clear();
    }

    void install(Index data) {
        finishing = false;
        paletteStates = new BlockState[data.plan.palette.size()];
        plan = data.plan;
        chart = data.chart;
        ox = data.ox; oy = data.oy; oz = data.oz; oid = data.oid;
        soft = data.soft; fixtures = data.fixtures; softLeft.clear();
        byChunk = data.byChunk;
        order = new ArrayList<>(byChunk.keySet());
        orderedAt = Long.MIN_VALUE;
        felling.clear();
        curvesDone.clear();
        ponds = new CampaignCityPonds();
    }

    /**
     * Writes up to {@code budget} blocks of one chunk, journaled; returns blocks written. A position holding someone's block now
     * (placed after the virtual run: a player's build, a village, protection) is skipped and never overwritten; a position already
     * as planned is only kept (a restart re-running a chunk writes nothing twice). Written once (CITY-4 economy review M2): a
     * position the journal already holds was written before and is never written again, so a block mined since (air now) is not put
     * back when a restart re-runs the chunk. True in {@code done[0]} when the chunk is done.
     */
    /**
     * RD-5 (screenshot 11-02: a shop's glazed front and every window showed loose glass "posts"): blocks are written with
     * UPDATE_KNOWN_SHAPE and no neighbour updates, so a glass pane, iron bars, a wall, a fence or a stair keeps the bare state of
     * its palette entry and never joins its neighbours. Once a chunk is finished, each such block in it - and in the finished
     * chunks beside it, whose border blocks now have new neighbours - takes the shape its neighbours give it. Returns blocks changed.
     */
    int reshape(ServerLevel l, long chunk, java.util.Set<Long> finished) {
        int cx = ChunkPos.getX(chunk), cz = ChunkPos.getZ(chunk), changed = 0;
        long[] around = {chunk, ChunkPos.asLong(cx + 1, cz), ChunkPos.asLong(cx - 1, cz), ChunkPos.asLong(cx, cz + 1), ChunkPos.asLong(cx, cz - 1)};
        for (long c : around) {
            if (c != chunk && !finished.contains(c)) continue;
            int[] list = byChunk.get(c);
            if (list == null) continue;
            var loaded = l.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c));
            if (loaded == null) continue;
            int before = changed;
            try {
                for (int q = 1; q < list.length; q++) {
                    int i = list[q];
                    pos.set(ox[i], oy[i], oz[i]);
                    BlockState cur = loaded.getBlockState(pos);
                    if (!connects(cur)) continue;
                    // Only edge cells can need another chunk. Missing neighbours are retried in the final pass.
                    int x = ox[i] & 15, z = oz[i] & 15;
                    if ((x == 0 || x == 15 || z == 0 || z == 15) && !shapeNeighboursLoaded(l, pos)) continue;
                    BlockState want = Block.updateFromNeighbourShapes(cur, l, pos);
                    if (want != cur && l.setBlock(pos, want, FLAGS)) changed++;
                }
            } finally {
                if (changed != before) CampaignFarPreparation.changed(l, ChunkPos.getX(c), ChunkPos.getZ(c));
            }
        }
        return changed;
    }

    /** Blocks whose state depends on their neighbours: panes and bars, walls, fences, stairs (corner shapes). */
    static boolean connects(BlockState s) {
        Block b = s.getBlock();
        return b instanceof net.minecraft.world.level.block.CrossCollisionBlock || b instanceof net.minecraft.world.level.block.WallBlock || b instanceof net.minecraft.world.level.block.StairBlock;
    }

    static boolean shapeNeighboursLoaded(ServerLevel level, BlockPos pos) {
        int x = pos.getX(), z = pos.getZ();
        return level.getChunkSource().getChunkNow((x - 1) >> 4, z >> 4) != null
                && level.getChunkSource().getChunkNow((x + 1) >> 4, z >> 4) != null
                && level.getChunkSource().getChunkNow(x >> 4, (z - 1) >> 4) != null
                && level.getChunkSource().getChunkNow(x >> 4, (z + 1) >> 4) != null;
    }

    /**
     * CITY-36: may a nature block go where {@code cur} is now: into air, anything that gives way (grass, water, a snow layer),
     * plants of any kind (flowers, saplings, bushes), or the ground where it is ground itself (a reed's bank, the litter, scree);
     * never into the land's own logs and leaves or stone a boulder would sink into, nor a block anyone placed.
     */
    static boolean takes(BlockState cur, BlockState want) {
        return cur.isAir() || cur.canBeReplaced() || CampaignNatural.plant(cur) || (CampaignNatural.ground(want) && CampaignNatural.ground(cur));
    }

    /* CITY-15: once the plan blocks are in, the chunk's trees come down ({@link CampaignCityFelling}); the chunk is done after them.
     * {@code finished}: the chunks already done (their plan is written, so their positions may be felled too). */
    int write(ServerLevel l, CampaignRoadJournal journal, RoadGroundProbe ground, long chunk, int budget, IntFunction<BlockState> stateOf, boolean[] done, java.util.Set<Long> finished) {
        int[] list = byChunk.get(chunk);
        done[0] = false;
        if (list == null) { done[0] = true; return 0; }
        CampaignCityPondStep safe = ponds.beforeChunk(l, journal, ground, this, chunk, budget, stateOf);
        int at = list[0], written = safe.writes();
        if (!safe.ready() || written >= budget) return written;
        // The real city probe can read the same loaded chunk throughout this synchronous slice.
        // Other builders may supply a different RoadGroundProbe with their own classification rules.
        CampaignRoadGround city = ground instanceof CampaignRoadGround real ? real : null;
        var loaded = city != null ? city.cityChunk(chunk) : null;
        if (city != null && loaded == null) return written;
        boolean unsafe = ponds.unsafe(chunk);
        int beforePlacement = written;
        try {
            while (at < list.length - 1 && written < budget && (!remoteWriting || CampaignConstruction.cityWork(l))) {
                int i = list[1 + at++];
                if(CampaignTrunkRoads.net().reserved(ox[i],oz[i],0))continue;
                if(inlineCheck && !keepColumns.isEmpty() && keepColumns.contains(CityPlan.cell(ox[i],oz[i]))) continue;
                pos.set(ox[i], oy[i], oz[i]);
                long key = pos.asLong();
                boolean placed = journal.placed.containsKey(key);
                BlockState cur, want;
                if (city != null) {
                    cur = loaded.getBlockState(pos);
                    if (placed && !CampaignCityPonds.preparedPondBlock(journal, key, cur)) continue;
                    want = stateOf.apply(oid[i]);
                    // Trees still need a journal entry and track junctions still need the merge logic.
                    if (cur == want && !placed && journal.zone < 200 && journal.stale.isEmpty()
                            && (cur.isAir() || !CampaignCityFelling.part(cur))) continue;
                    if (city.cityKeep(loaded, pos, cur)) continue;
                } else {
                    if (placed && !CampaignCityPonds.preparedPondBlock(journal, key, l.getBlockState(pos))) continue;
                    if (ground.classify(ox[i], oy[i], oz[i]) == RoadGroundProbe.KEEP
                            && !CampaignRoads.placedByRoads(l, pos, l.getBlockState(pos))) continue;
                    want = stateOf.apply(oid[i]);
                    cur = l.getBlockState(pos);
                }
                if (CampaignRailBlocks.track(cur)) {
                    if (journal.zone < 200 || want == null || !CampaignRailBlocks.track(want)) continue;
                    want = CampaignRailBlocks.merge(cur,want);
                    if (want == cur) continue;
                }
                if (plan.radius > 0 && (soft[i] || (!plan.farm.isEmpty() && plan.farmAt(ox[i], oz[i])))
                        && CampaignRoads.placedByRoads(l, pos, cur)) continue;
                if (want == null) continue;
                if ((unsafe && ponds.skipScenery(chunk, soft[i], plan.embankment.contains(CityPlan.cell(ox[i], oz[i])), want))
                        || !CampaignCityPonds.waterSupport(l, pos, want, cur)) continue;
                if (soft[i] && cur != want) {
                    // CITY-36: the land's own stands - its trees, rocks and whatever else is there now; a trunk, a cane or a cactus not
                    // begun is not gone on with higher up (no piece of stem over a branch of the land's own tree)
                    long col = CityPlan.cell(ox[i], oz[i]);
                    boolean stem = CampaignCityFelling.log(want) || want.is(net.minecraft.world.level.block.Blocks.SUGAR_CANE) || want.is(net.minecraft.world.level.block.Blocks.CACTUS);
                    // Recolour a fractional slope only after village, road and water protection.
                    // Keep its exact shape/fluid, never let scenery fill a partial support to a cube.
                    TerraceBlock target = plan.layeredNature && cur.getBlock() instanceof TerraceBlock && CampaignNatural.ground(want)
                            ? TerracePalette.forMaterial(want.getBlock()) : null;
                    if (target != null) {
                        want = target.slice(cur.getValue(TerraceBlock.LAYERS), cur.getValue(TerraceBlock.WATER));
                    } else if ((stem && softLeft.contains(col)) || !takes(cur, want)) { softLeft.add(col); continue; }
                }
                if (cur == want) {
                    // CITY-15: the plan's own log or leaves already standing there (an oak street tree in an oak wood) is noted as placed,
                    // so the felling after the chunk (natural tree blocks are those the journal does not hold) leaves it
                    if (CampaignCityFelling.part(want)) journal.note(pos, cur, want);
                    else journal.keep(pos);
                    continue;
                }
                journal.note(pos, cur, want);
                if (l.setBlock(pos, want, FLAGS)) {
                    written++;
                    // CITY-17: the station's train station and buffer stop target its track (their block entities' data)
                    if (want.hasBlockEntity()) {
                        CampaignRailBlocks.bind(l, pos.immutable(), want, plan);
                        String[] lines = plan.signs.get(pos.asLong());
                        if (lines != null && l.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign) {
                            var text = sign.getFrontText();
                            for (int row = 0; row < lines.length; row++)
                                text = text.setMessage(row, net.minecraft.network.chat.Component.literal(lines[row]));
                            sign.setText(text, true);
                            sign.setText(text, false);
                            sign.setChanged();
                        }
                    }
                }
            }
        } finally {
            // Plan entries are grouped by chunk. Invalidate once, also on a failed block-entity bind.
            if (written > beforePlacement) CampaignFarPreparation.changed(l, ChunkPos.getX(chunk), ChunkPos.getZ(chunk));
        }
        list[0] = at;
        if (at >= list.length - 1 && written < budget && (!remoteWriting || CampaignConstruction.cityWork(l))) {
            CampaignCityFelling f = felling.get(chunk);
            if (f == null) felling.put(chunk, f = new CampaignCityFelling(this, chunk));
            CampaignCityFellLevel world = new CampaignCityFellLevel(l, remoteWriting);
            int slices = 0;
            int sliceLimit = remoteWriting && CampaignConstruction.moreCityWork() && CampaignConstruction.spareConstruction(l) ? 128 : 16;
            do {
                written += f.step(world, this, journal, chunk, budget - written, finished);
            } while (!f.done() && written < budget && ++slices < sliceLimit && CampaignConstruction.moreCityWork());
            if (f.done()) { felling.remove(chunk); done[0] = true; }
        }
        return written;
    }
}

