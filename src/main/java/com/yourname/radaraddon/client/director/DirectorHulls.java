package com.yourname.radaraddon.client.director;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.yourname.radaraddon.client.observer.ReplayMeshes;
import com.yourname.radaraddon.client.observer.replay.ReplayBlock;
import com.yourname.radaraddon.client.observer.replay.ReplayBody;
import com.yourname.radaraddon.client.observer.replay.ReplayVec3;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ClientShip;

import java.io.IOException;
import java.util.*;

/** Incremental fallback for ships that leave client range before export. No render buffers or BE data. */
final class DirectorHulls {
    private static final int LIMIT = ReplayMeshes.BODY_BUDGET, CELLS = 24576;
    private static DirectorHulls recording;
    private final List<DirectorHullScan> scans = new ArrayList<>(LIMIT);
    final Map<Long, ReplayBody> bodies = new LinkedHashMap<>();
    private int cursor, total;

    static void start(String takeId) { recording = new DirectorHulls(); }
    static DirectorHulls finish() {
        DirectorHulls done = recording;
        recording = null;
        return done;
    }

    static void track(ClientShip ship) {
        DirectorHulls r = recording;
        if (r == null || r.scans.size() >= LIMIT) return;
        for (int i = 0; i < r.scans.size(); i++) if (r.scans.get(i).id == ship.getId()) return;
        AABBic box = ship.getShipAABB();
        if (box != null) r.scans.add(new DirectorHullScan(ship.getId(), box));
    }

    static void tick(ClientLevel level) {
        DirectorHulls r = recording;
        if (r == null || r.scans.isEmpty() || r.total >= CELLS || !VsPhysics.isLiveLevel(level)) return;
        long deadline = System.nanoTime() + 250_000L;
        int done = 0;
        for (int i = 0; i < 8 && r.total < CELLS && done < r.scans.size(); i++) {
            DirectorHullScan scan = r.scans.get(r.cursor++ % r.scans.size());
            if (scan.done()) done++;
            else r.total += scan.advance(level, Math.min(64, CELLS - r.total));
            if (System.nanoTime() >= deadline) break;
        }
    }

    // Ownership transfers to the existing take writer at stop. Serialize immutable block states once per palette.
    void write(JsonWriter out) throws IOException {
        Map<BlockState, String> states = new IdentityHashMap<>();
        out.name("hulls").beginArray();
        for (DirectorHullScan scan : scans) {
            out.beginArray().value(scan.id).value(scan.x).value(scan.y).value(scan.z)
                    .value(scan.nx).value(scan.ny).value(scan.nz).value(scan.complete());
            out.beginArray();
            for (DirectorHullCell cell : scan.blocks) {
                String state = states.computeIfAbsent(cell.state(), s -> NbtUtils.writeBlockState(s).toString());
                if (state.length() <= 1024)
                    out.beginArray().value(cell.x()).value(cell.y()).value(cell.z()).value(state).endArray();
            }
            out.endArray().endArray();
        }
        out.endArray();
        // Keep the v2 hull tuple unchanged. Only record a dependency, never arbitrary BE NBT.
        out.name("occupiedMounts").beginArray();
        for (DirectorHullScan scan : scans) for (DirectorHullCell cell : scan.blocks) {
            if (cell.occupied()) out.value(BlockPos.asLong(scan.x + cell.x(), scan.y + cell.y(), scan.z + cell.z()));
        }
        out.endArray();
        out.name("activeMounts").beginArray();
        for (DirectorHullScan scan : scans) for (DirectorHullCell cell : scan.blocks) {
            if (cell.active()) out.value(BlockPos.asLong(scan.x + cell.x(), scan.y + cell.y(), scan.z + cell.z()));
        }
        out.endArray();
    }

    final Set<Long> activeMounts = new HashSet<>();
    Set<Long> occupiedMounts;

    void readMounts(JsonReader in, boolean active) throws IOException {
        if (!active && occupiedMounts != null) throw new IOException("重复 occupiedMounts");
        Set<Long> positions = active ? activeMounts : (occupiedMounts = new HashSet<>());
        in.beginArray();
        while (in.hasNext()) {
            if (positions.size() >= CELLS || !positions.add(in.nextLong()))
                throw new IOException("活动部件数量或坐标无效");
        }
        in.endArray();
    }

    void read(JsonReader in) throws IOException {
        in.beginArray();
        while (in.hasNext()) {
            in.beginArray();
            long id = in.nextLong();
            if (bodies.size() >= LIMIT || bodies.containsKey(id)) throw new IOException("船体数量或编号无效");
            ReplayVec3 origin = new ReplayVec3(in.nextInt(), in.nextInt(), in.nextInt());
            int nx = in.nextInt(), ny = in.nextInt(), nz = in.nextInt();
            if (nx <= 0 || ny <= 0 || nz <= 0) throw new IOException("船体尺寸无效");
            boolean complete = in.nextBoolean();
            List<ReplayBlock> blocks = new ArrayList<>();
            in.beginArray();
            while (in.hasNext()) {
                if (++total > CELLS) throw new IOException("船体缓存超过上限");
                in.beginArray();
                int x = in.nextInt(), y = in.nextInt(), z = in.nextInt();
                String state = in.nextString();
                if (x < 0 || x >= nx || y < 0 || y >= ny || z < 0 || z >= nz || state.length() > 1024)
                    throw new IOException("无效船体方块");
                blocks.add(new ReplayBlock(x, y, z, state));
                in.endArray();
            }
            in.endArray();
            in.endArray();
            // Mesh coordinates start at zero. Subtract the recorded pivot in double precision before drawing.
            bodies.put(id, new ReplayBody(id, "ship_" + id, nx, ny, nz, 0, new ReplayVec3(0, 0, 0),
                    blocks, complete, "", id));
            origins.put(id, origin);
        }
        in.endArray();
    }

    final Map<Long, ReplayVec3> origins = new HashMap<>();
}

record DirectorHullCell(int x, int y, int z, BlockState state, boolean occupied, boolean active) {}

final class DirectorHullScan {
    final long id;
    final int x, y, z, nx, ny, nz;
    final List<DirectorHullCell> blocks = new ArrayList<>();
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final long cells;
    private int next;
    private boolean missing;
    private long waitingSince = -1;

    DirectorHullScan(long id, AABBic box) {
        this.id = id;
        x = box.minX(); y = box.minY(); z = box.minZ();
        nx = box.maxX() - x + 1; ny = box.maxY() - y + 1; nz = box.maxZ() - z + 1;
        cells = (long) nx * ny * nz;
    }

    boolean done() { return next >= Math.min(cells, 524288L) || blocks.size() >= 8192; }
    boolean complete() { return !missing && next == cells; }

    int advance(ClientLevel level, int budget) {
        int count = 0;
        var ship=VsPhysics.clientShip(level,id);
        var activeChunks=ship==null?null:ship.getActiveChunksSet();
        for (int i = 0; i < budget && !done(); i++) {
            int index = next++, dx = index % nx, dz = index / nx % nz, dy = index / nx / nz;
            pos.set(x + dx, y + dy, z + dz);
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (level.isOutsideBuildHeight(pos)) { missing=true; continue; }
            if (chunk==null) {
                // The AABB may extend beyond the last occupied chunk after the barrel is assembled.
                // VS does not send those empty corners. Never mark a missing active chunk complete.
                if(activeChunks!=null && activeChunks.getSize()>0 && !activeChunks.contains(pos.getX() >> 4,pos.getZ() >> 4)) continue;
                if(waitingSince<0) waitingSince=level.getGameTime();
                if(ship!=null && level.getGameTime()-waitingSince<12) { next--; break; }
                missing=true; continue;
            }
            BlockState state = chunk.getBlockState(pos);
            if (!state.isAir()) {
                var be = state.hasBlockEntity() ? chunk.getBlockEntities().get(pos) : null;
                boolean active = be instanceof com.yourname.radaraddon.limb.LimbBaseBlockEntity limb && limb.assembled()
                        || be instanceof com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity bearing
                        && bearing.isRunning();
                blocks.add(new DirectorHullCell(dx, dy, dz, state, be != null && !be.isRemoved(), active));
                count++;
            }
        }
        return count;
    }
}
