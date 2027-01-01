package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;

/** Real remote city work. It borrows one chunk from the active DH/FarMesh global non-ticking preparation queue, never an entire band. */
final class CampaignCityFarWork {
    static final long SLICE_NANOS = 500_000L;
    final CityFarWindow window;
    final UUID owner;
    private final CampaignFarLease lease;
    private final boolean nativeDh;
    private final boolean construction;
    int chunkIndex, columnAt, verifyIndex, verifyAt;
    private long held = Long.MIN_VALUE;
    private long secondHeld = Long.MIN_VALUE, pairSince, curveRetryAt;
    private ServerLevel heldLevel;
    private List<Long> verifyChunks = List.of();
    private List<Long> shapeChunks;
    private final Set<Long> shapeHeld = new LinkedHashSet<>();
    private int shapeIndex, shapeAt = 1, shapeScanAt = 1;
    private boolean shapeNeighboursKnown;
    private boolean remoteLease;

    CampaignCityFarWork(ServerLevel level, int x0, int z0, int size, UUID owner) {
        this.window = new CityFarWindow(x0, z0, size);
        this.owner = owner;
        this.construction = level != null && CampaignConstruction.enabled(level);
        this.nativeDh = level != null && CampaignFarPreparation.nativeObserved(level, x0 + size / 2, z0 + size / 2, size * 0.7071067811865476 + 16.0);
        this.lease = new CampaignFarLease(owner, nativeDh);
    }

    /** The loaded-only final shape cursor never reads its snapshot rectangle or acquires preparation tickets. */
    static CampaignCityFarWork loadedShapes(UUID owner) {
        return new CampaignCityFarWork(null, 0, 0, 1, owner);
    }

    static boolean allowed(ServerLevel level, int x, int z, int size) {
        // observes performs the live-Level/world/player checks before touching server state.
        return CityFarWindow.valid((long) x - size / 2, (long) z - size / 2, size)
                && (CampaignConstruction.enabled(level) || CampaignFarPreparation.observes(level, x, z, size * 0.7071067811865476 + 16.0));
    }

    static boolean hasBudget(ServerLevel level, int x, int z, int size) {
        if (CampaignConstruction.enabled(level)) return CampaignConstruction.cityAdmitted(level);
        return CampaignFarPreparation.hasBudget(level, CampaignFarPreparation.nativeObserved(level, x, z, size * 0.7071067811865476 + 16.0));
    }

    boolean nativeDh() { return nativeDh; }
    boolean hasBudget(ServerLevel level) { return construction ? CampaignConstruction.cityAdmitted(level) : CampaignFarPreparation.hasBudget(level, nativeDh); }
    boolean observed(ServerLevel level) {
        if (construction) return CampaignConstruction.enabled(level);
        double x = window.x0 + window.size / 2, z = window.z0 + window.size / 2;
        double extent = window.size * 0.7071067811865476 + 16.0;
        return nativeDh ? CampaignFarPreparation.nativeObserved(level, x, z, extent)
                : CampaignFarPreparation.legacyObserved(level, x, z, extent);
    }

    boolean claim(ServerLevel level, long key) {
        if (heldLevel != level || held != key || secondHeld != Long.MIN_VALUE || !shapeHeld.isEmpty()) { release(level); heldLevel = level; held = key; }
        // Resident chunks need no new generation request. Recheck on every slice, never retain a chunk object.
        if (construction && !lease.holds(key) && resident(level,key)) return true;
        remoteLease = true;
        return lease.prepare(level, key);
    }

    private final CityReadyWindow writes = new CityReadyWindow();
    private long partial = Long.MIN_VALUE;
    private int partialAt = -1;
    int bypassed;

    // Never abandon an in-progress pond for another chunk. Keep it first across distance re-sorts.
    void reordered(List<Long> order) {
        writes.reset();
        lease.retainFirst(order);
        remoteLease = lease.any();
        partialAt = partial == Long.MIN_VALUE ? -1 : order.indexOf(partial);
        if (partialAt < 0) partial = Long.MIN_VALUE;
    }

    int claimWrite(ServerLevel level, List<Long> order, int at, Set<Long> done) {
        long head = order.get(at);
        boolean ready = claim(level, head);
        if (!construction) return ready ? at : -1;
        // Warm even when the current chunk was already loaded. Release on the same four-chunk
        // boundary as before, and never request a ticket for a lookahead candidate.
        if (CampaignConstruction.moreCityWork()) {
            int end = Math.min(order.size(), (at / 4 + 1) * 4);
            for (int i = at + 1; i < end; i++) {
                long next = order.get(i);
                if (!done.contains(next) && !resident(level, next)) lease.prepare(level, next);
            }
            remoteLease = lease.any();
        }
        if (partialAt > at && order.get(partialAt) == partial) {
            if (resident(level, partial) && (!lease.holds(partial) || lease.prepare(level, partial))) return partialAt;
            // The partial writer itself went cold. Promote it once for a normal ticket on the next turn.
            release(level);
            order.remove(partialAt);
            order.add(at, partial);
            partialAt = at;
            writes.reset();
            return -1;
        }
        if (ready) return at;
        if (head == partial || !CampaignConstruction.spareConstruction(level)) return -1;
        int found = writes.behind(order, at, done, CampaignConstruction::moreCityWork,
                key -> resident(level, key) && (!lease.holds(key) || lease.prepare(level, key)));
        if (found >= 0) bypassed++;
        return found;
    }

    void incomplete(List<Long> order, int chosen) {
        partial = order.get(chosen);
        partialAt = chosen;
    }

    void wrote(ServerLevel level, List<Long> order, int at, int chosen) {
        partial = Long.MIN_VALUE;
        partialAt = -1;
        if (at != chosen) {
            lease.release(order.get(chosen));
            remoteLease = lease.any();
            return;
        }
        if (construction && remoteLease && at + 1 < order.size() && at % 4 != 3) {
            lease.release(held);
            held = order.get(at + 1);
            remoteLease = lease.any();
        } else release(level);
    }

    // Rotate after bounded batches. The construction backend still owns the
    // global FULL concurrency limit, and no asynchronous result is waited on.
    private static final int SURVEY_BATCH = 16;
    private static final int SHAPE_BATCH = 4;

    private static boolean resident(ServerLevel l,long key){
        int x=ChunkPos.getX(key),z=ChunkPos.getZ(key);
        return CampaignConstruction.valid(l,x,z) && l.getChunkSource().getChunkNow(x,z)!=null;
    }
    // Release a batch at a fixed boundary so roads and other cities get a turn.
    private boolean captureChunk(ServerLevel l){
        long current=window.key(chunkIndex);
        if(!construction) return claim(l,current);
        if(heldLevel!=l || held!=current) { release(l);heldLevel=l;held=current; }
        boolean ready=(!lease.holds(current) && resident(l,current)) || lease.prepare(l,current);
        int end=Math.min(window.chunks(),(chunkIndex/SURVEY_BATCH+1)*SURVEY_BATCH);
        end=Math.min(end,chunkIndex+4);
        for(int i=chunkIndex+1;i<end;i++){
            long next=window.key(i);
            if(!resident(l,next))lease.prepare(l,next);
        }
        remoteLease=lease.any();
        return ready;
    }

    void pause(ServerLevel level) { if (remoteLease) release(level); }

    void release(ServerLevel level) {
        // The lease remembers its original level/backend even after a mode or world change.
        lease.release();
        shapeHeld.clear(); shapeNeighboursKnown = false; shapeScanAt = 1;
        held = Long.MIN_VALUE;
        secondHeld = Long.MIN_VALUE;
        heldLevel = null;
        remoteLease = false;
    }

    /** Reads the same real columns as the near-city path. Returns true only after the entire rectangle is captured. */
    boolean snapshot(ServerLevel level, CampaignCityWork work) {
        int slices = CityPlanningSlice.heapPressure() >= 2 ? 1 : CityReadyWindow.slices(construction && CampaignConstruction.moreCityWork()
                && CampaignConstruction.spareConstruction(level));
        for (int step = 0; ; step++) {
            int before = work.snapX;
            if (snapshotSlice(level, work)) return true;
            if (work.snapX == before || step + 1 >= slices || !CampaignConstruction.moreCityWork()) return false;
        }
    }

    private boolean snapshotSlice(ServerLevel level, CampaignCityWork work) {
        if (chunkIndex >= window.chunks()) return true;
        if (!captureChunk(level)) return false;
        CampaignRoadGround ground = new CampaignRoadGround(level);
        var chunk = ground.cityChunk(window.key(chunkIndex));
        if (chunk == null) return false;
        int lowX = window.lowX(chunkIndex), lowZ = window.lowZ(chunkIndex);
        int depth = window.depth(chunkIndex), cells = window.width(chunkIndex) * depth;
        BlockPos.MutableBlockPos pos = work.pos;
        long started = System.nanoTime();
        int count = 0;
        while (columnAt < cells && (count == 0 || System.nanoTime() - started < SLICE_NANOS)) {
            int x = lowX + columnAt / depth, z = lowZ + columnAt % depth;
            int floor = ground.floor(chunk, x, z), water = Integer.MIN_VALUE;
            var fluid = chunk.getFluidState(pos.set(x, floor, z));
            if (CampaignCityPonds.landscapeFluid(fluid)) {
                int y = floor;
                while (y < level.getMaxBuildHeight() - 1 && CampaignCityPonds.landscapeFluid(chunk.getFluidState(pos.set(x, y + 1, z)))) y++;
                water = y;
            } else if (!fluid.isEmpty()) work.heights.blocked.add(CityPlan.cell(x, z));
            work.heights.set(x, z, floor - 1, water);
            columnAt++; work.snapX++; count++;
        }
        if (columnAt == cells) {
            columnAt=0;chunkIndex++;
            if(construction && remoteLease && chunkIndex<window.chunks() && chunkIndex%SURVEY_BATCH!=0){
                lease.release(held);held=window.key(chunkIndex);remoteLease=lease.any();
            } else release(level);
        }
        return chunkIndex == window.chunks();
    }

    void startVerify(CampaignCityWork work) {
        verifyChunks = new ArrayList<>(work.byChunk.keySet());
        verifyChunks.sort(Comparator.comparingInt((Long key) -> ChunkPos.getX(key)).thenComparingInt(ChunkPos::getZ));
        verifyIndex = 0; verifyAt = 1;
    }

    /** The original protected-column check, now with one real chunk held throughout the slice. */
    boolean verify(ServerLevel level, CampaignCityWork work) {
        int slices = CityReadyWindow.slices(construction && CampaignConstruction.moreCityWork()
                && CampaignConstruction.spareConstruction(level));
        for (int step = 0; ; step++) {
            int before = work.verifyAt;
            if (verifySlice(level, work)) return true;
            if (work.verifyAt == before || step + 1 >= slices || !CampaignConstruction.moreCityWork()) return false;
        }
    }

    private boolean verifySlice(ServerLevel level, CampaignCityWork work) {
        if (verifyIndex >= verifyChunks.size()) return true;
        long key = verifyChunks.get(verifyIndex);
        boolean ready = claim(level, key);
        if (construction && CampaignConstruction.moreCityWork()) {
            int end = Math.min(verifyChunks.size(), (verifyIndex / 4 + 1) * 4);
            for (int i = verifyIndex + 1; i < end; i++) {
                long next = verifyChunks.get(i);
                if (!resident(level, next)) lease.prepare(level, next);
            }
            remoteLease = lease.any();
        }
        if (!ready) return false;
        int[] indices = work.byChunk.get(key);
        CampaignRoadGround ground = new CampaignRoadGround(level);
        var chunk = ground.cityChunk(key);
        if (chunk == null) return false;
        long started = System.nanoTime();
        int count = 0;
        int limit=construction && CampaignConstruction.citySpare(level)?1024:256;
        var trunks=CampaignTrunkRoads.net();
        while (verifyAt < indices.length && count < limit && (count == 0 || System.nanoTime() - started < SLICE_NANOS)) {
            int i = indices[verifyAt++]; count++; work.verifyAt++;
            if(trunks.reserved(work.ox[i],work.oz[i],0)) {
                work.blockedSome |= work.heights.blocked.add(CityPlan.cell(work.ox[i],work.oz[i]));
                continue;
            }
            work.pos.set(work.ox[i], work.oy[i], work.oz[i]);
            if (ground.cityKeep(chunk, work.pos, chunk.getBlockState(work.pos)))
                work.blockedSome |= work.heights.blocked.add(CityPlan.cell(work.ox[i], work.oz[i]));
        }
        if (verifyAt == indices.length) {
            verifyIndex++; verifyAt = 1;
            if (construction && remoteLease && verifyIndex < verifyChunks.size() && verifyIndex % 4 != 0) {
                lease.release(held); held = verifyChunks.get(verifyIndex);
                remoteLease = lease.any();
            } else release(level);
        }
        return verifyIndex == verifyChunks.size();
    }

    boolean holdsCurvePair() { return remoteLease && (secondHeld != Long.MIN_VALUE || !shapeHeld.isEmpty()); }

    /** Final connections use only this chunk and the cardinal neighbours actually touched by its panes/walls/stairs. */
    int completedShapes() { return shapeIndex; }

    void resumeShapes(int done, int total) {
        if (shapeChunks == null && done > 0 && done < total) shapeIndex = done;
    }

    boolean shapes(ServerLevel level, CampaignCityWork work, boolean groupAvailable, boolean remote) {
        int steps = MainlandBudget.shapeSteps(construction && remote && CampaignConstruction.moreCityWork()
                && CampaignConstruction.spareConstruction(level));
        for (int step = 0; ; step++) {
            int index = shapeIndex, scan = shapeScanAt, at = shapeAt;
            if (shapeSlice(level, work, groupAvailable, remote)) return true;
            if ((shapeIndex == index && shapeScanAt == scan && shapeAt == at)
                    || step + 1 >= steps || !CampaignConstruction.moreCityWork()) return false;
        }
    }

    private boolean shapeReady(ServerLevel level, long key) {
        // Resident chunks are rechecked each slice and never retained across ticks.
        if (construction && !lease.holds(key) && resident(level, key)) return true;
        return lease.prepare(level, key);
    }

    private boolean shapeSlice(ServerLevel level, CampaignCityWork work, boolean groupAvailable, boolean remote) {
        if (shapeChunks == null) {
            shapeChunks = new ArrayList<>(work.byChunk.keySet());
            shapeChunks.sort(Comparator.comparingInt((Long key) -> ChunkPos.getX(key)).thenComparingInt(ChunkPos::getZ));
        }
        if (shapeIndex >= shapeChunks.size()) return true;
        if (!groupAvailable || level.getGameTime() < curveRetryAt) return false;
        long key = shapeChunks.get(shapeIndex);
        if (heldLevel != level || held != key || secondHeld != Long.MIN_VALUE) {
            release(level); heldLevel = level; held = key; pairSince = level.getGameTime();
        }
        shapeHeld.add(key);
        remoteLease = remote;
        boolean currentReady = remote ? shapeReady(level, key)
                : level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key)) != null;
        // Overlap cold reads inside the existing four-chunk lease, never past its release boundary.
        if (!currentReady && construction && remote && CampaignConstruction.moreCityWork()
                && CampaignConstruction.spareConstruction(level)) {
            int end = Math.min(shapeChunks.size(), (shapeIndex / SHAPE_BATCH + 1) * SHAPE_BATCH);
            for (int i=shapeIndex+1; i<end; i++) {
                long next=shapeChunks.get(i);
                if (!lease.holds(next) && !resident(level,next)) lease.prepare(level,next);
            }
        }
        if (!currentReady) {
            if (remote && level.getGameTime()-pairSince >= 100) {
                release(level);
                curveRetryAt = level.getGameTime()+20;
            }
            return false;
        }
        var chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
        if (chunk == null) return false;
        int limit = construction && remote && CampaignConstruction.moreCityWork()
                && CampaignConstruction.spareConstruction(level) ? 4096 : 256;
        int[] indices = work.byChunk.get(key);
        if (!shapeNeighboursKnown) {
            int count = 0;
            long started = System.nanoTime();
            while (shapeScanAt < indices.length && count < limit && (count == 0 || System.nanoTime() - started < SLICE_NANOS)) {
                int i = indices[shapeScanAt++], x = work.ox[i], z = work.oz[i]; count++;
                // Interior cells cannot introduce a dependency on any other chunk.
                // The apply pass still reads the current state of every cell.
                if ((x & 15) != 0 && (x & 15) != 15 && (z & 15) != 0 && (z & 15) != 15) continue;
                if (!CampaignCityWork.connects(chunk.getBlockState(work.pos.set(x, work.oy[i], z)))) continue;
                shapeNeighbours(x, z);
            }
            if (shapeScanAt < indices.length) return false;
            shapeNeighboursKnown = true; pairSince = level.getGameTime();
        }
        if (limit > 256 && !CampaignConstruction.moreCityWork()) return false;
        boolean ready = true;
        for (long neighbour : shapeHeld)
            ready &= remote ? shapeReady(level, neighbour)
                    : level.getChunkSource().getChunkNow(ChunkPos.getX(neighbour), ChunkPos.getZ(neighbour)) != null;
        if (!ready) {
            if (level.getGameTime() - pairSince >= 100) { release(level); curveRetryAt = level.getGameTime() + 100; }
            return false;
        }
        int count = 0; boolean changed = false;
        long started = System.nanoTime();
        while (shapeAt < indices.length && count < limit && (count == 0 || System.nanoTime() - started < SLICE_NANOS)) {
            int i = indices[shapeAt]; count++;
            work.pos.set(work.ox[i], work.oy[i], work.oz[i]);
            var before = chunk.getBlockState(work.pos);
            if (!CampaignCityWork.connects(before)) { shapeAt++; continue; }
            // The pre-scan spans ticks: another server action can introduce a new pane/wall/stair afterwards.
            // Register its current dependencies and keep this exact operation pending until they are loaded.
            // The remote path prepares newly discovered dependencies on its next bounded step.
            int x = work.ox[i], z = work.oz[i];
            boolean edge = (x & 15) == 0 || (x & 15) == 15 || (z & 15) == 0 || (z & 15) == 15;
            if (edge) shapeNeighbours(x, z);
            if (edge && !CampaignCityWork.shapeNeighboursLoaded(level, work.pos)) {
                pairSince = level.getGameTime();
                break;
            }
            var after = Block.updateFromNeighbourShapes(before, level, work.pos);
            if (before != after) changed |= level.setBlock(work.pos, after, CampaignCityWork.FLAGS);
            shapeAt++;
        }
        if (changed) CampaignFarPreparation.changed(level, ChunkPos.getX(key), ChunkPos.getZ(key));
        if (shapeAt >= indices.length) {
            shapeIndex++;
            shapeAt = shapeScanAt = 1;
            shapeNeighboursKnown = false;
            // Adjacent columns commonly share the same border dependencies.
            // Keep their leases for at most four chunks (<=20 distinct keys).
            if (construction && remote && shapeIndex < shapeChunks.size() && shapeIndex % SHAPE_BATCH != 0) {
                held = shapeChunks.get(shapeIndex);
                pairSince = level.getGameTime();
                shapeHeld.clear();
            } else release(level);
        }
        return shapeIndex == shapeChunks.size();
    }

    private void shapeNeighbours(int x, int z) {
        shapeHeld.add(ChunkPos.asLong((x - 1) >> 4, z >> 4));
        shapeHeld.add(ChunkPos.asLong((x + 1) >> 4, z >> 4));
        shapeHeld.add(ChunkPos.asLong(x >> 4, (z - 1) >> 4));
        shapeHeld.add(ChunkPos.asLong(x >> 4, (z + 1) >> 4));
    }

    /** Only one city may reserve a curve pair at once, avoiding two one-ticket holders waiting on each other. */
    int curves(ServerLevel level, CampaignCityWork work, java.util.Set<Long> finished, boolean pairAvailable) {
        int left = work.plan.railCurves.size() - work.curvesDone.size();
        if (left == 0 || !pairAvailable || level.getGameTime() < curveRetryAt) return left;
        for (int n = 0; n < work.plan.railCurves.size(); n++) {
            int i = (work.curveCursor + n) % work.plan.railCurves.size();
            if (work.curvesDone.contains(i)) continue;
            double[] curve = work.plan.railCurves.get(i);
            long a = ChunkPos.asLong((int) Math.floor(curve[0]) >> 4, (int) Math.floor(curve[2]) >> 4);
            long b = ChunkPos.asLong((int) Math.floor(curve[3]) >> 4, (int) Math.floor(curve[5]) >> 4);
            if (!(finished.contains(a) || !work.byChunk.containsKey(a)) || !(finished.contains(b) || !work.byChunk.containsKey(b))) continue;
            if (heldLevel != level || held != a || secondHeld != b) { release(level); heldLevel = level; held = a; secondHeld = b; pairSince = level.getGameTime(); }
            remoteLease = true;
            boolean readyA = lease.prepare(level, a);
            boolean readyB = lease.prepare(level, b);
            if (readyA && readyB && work.attach(level, i, curve)) {
                work.curvesDone.add(i);
                CampaignFarPreparation.changed(level, ChunkPos.getX(a), ChunkPos.getZ(a));
                CampaignFarPreparation.changed(level, ChunkPos.getX(b), ChunkPos.getZ(b));
                release(level); return left - 1;
            }
            if (level.getGameTime() - pairSince >= 100) { release(level); curveRetryAt = level.getGameTime() + 100; }
            break;
        }
        return left;
    }
}
