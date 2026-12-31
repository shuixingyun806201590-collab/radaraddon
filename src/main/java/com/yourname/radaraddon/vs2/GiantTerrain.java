package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.invoke.MethodHandle;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.joml.Vector3ic;
import org.valkyrienskies.core.apigame.world.chunks.TerrainUpdate;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

/** Publish whole footprints. Only the level thread touches VS bookkeeping and the eviction timers. */
public final class GiantTerrain {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableTerrainVoxelFilter");
    private static volatile Map<ServerLevel,GiantTerrain> levels = Map.of();
    private static MethodHandle load;
    private static boolean hooked, failed;
    private static long skipped, fed, evicted;
    private final Map<?,?> known;
    private volatile LongOpenHashSet active;
    private final LongOpenHashSet withheld = new LongOpenHashSet();
    private final Long2IntOpenHashMap cold = new Long2IntOpenHashMap();
    private int budget;

    private GiantTerrain(Map<?,?> known) { this.known = known; }
    static boolean tracking() { return hooked && !levels.isEmpty(); }
    static boolean enabled() { return !OFF && !failed && VSPhysicsSoftTuner.options.terrainVoxelShipFilter; }

    static boolean cover(LongOpenHashSet set, AABB b, double speed, int margin) {
        if (b == null || !Double.isFinite(speed + b.minX + b.minZ + b.maxX + b.maxZ)) return false;
        double pad = margin + Math.min(192, speed * 2);
        int x0 = (int)Math.floor(b.minX - pad) >> 4, x1 = (int)Math.floor(b.maxX + pad) >> 4;
        int z0 = (int)Math.floor(b.minZ - pad) >> 4, z1 = (int)Math.floor(b.maxZ + pad) >> 4;
        if ((long)(x1-x0+1)*(z1-z0+1) > 16384 || set.size() > 131072) return false;
        for (int x=x0; x<=x1; x++) for (int z=z0; z<=z1; z++) set.add(ChunkPos.asLong(x,z));
        return true;
    }

    static void tick(MinecraftServer server) {
        if (!enabled() || !ShipyardBand.enabled()) { levels = Map.of(); return; }
        for (var state : levels.values()) state.budget = 4;
        if (!levels.isEmpty() && server.getTickCount() % 10 != 0) return;
        var cfg = VSPhysicsSoftTuner.options;
        Map<ServerLevel,GiantTerrain> next = new IdentityHashMap<>();
        for (var level : server.getAllLevels()) {
            var map = VsTerrainAhead.knownChunks(level);
            if (map == null || !VsPhysics.isLiveLevel(level)) continue;
            var state = levels.get(level);
            if (state == null || state.known != map) state = new GiantTerrain(map);
            LongOpenHashSet set = new LongOpenHashSet();
            if (!VsPhysics.terrainFootprint(level,set,cfg.terrainVoxelMarginBlocks)) continue;
            int r = cfg.terrainVoxelPlayerChunks;
            if (r > 0) for (var player : level.players()) {
                ChunkPos pos = player.chunkPosition();
                for (int x=-r; x<=r; x++) for (int z=-r; z<=r; z++) set.add(ChunkPos.asLong(pos.x+x,pos.z+z));
            }
            if (!state.cold.isEmpty()) state.cold.keySet().removeAll(set);
            state.active = set;
            next.put(level, state);
        }
        levels = Map.copyOf(next);
    }

    static boolean outside(LongOpenHashSet set, int x, int z) {
        return set != null && !ShipyardBand.maybeShipyardChunk(x,z) && !set.contains(ChunkPos.asLong(x,z));
    }

    public static boolean skip(ServerLevel level, ChunkAccess chunk, List<TerrainUpdate> updates, MethodHandle loader) {
        if (!hooked) { load = loader; hooked = true; }
        GiantTerrain state = levels.get(level);
        if (state == null || !level.getServer().isSameThread()) return false;
        ChunkPos pos = chunk.getPos();
        long key = pos.toLong();
        if (!outside(state.active, pos.x, pos.z)) {
            state.cold.remove(key);
            if (state.withheld.remove(key)) fed++;
            return false;
        }
        Object sections = state.known.get(pos);
        if (sections != null) {
            int seconds = VSPhysicsSoftTuner.options.terrainVoxelEvictSec;
            if (seconds <= 0 || !KrunchVoxelLifetime.guarding || !(sections instanceof List<?> list)) return false;
            int now = level.getServer().getTickCount();
            if (!state.cold.containsKey(key)) {
                if (state.cold.size() < 65536) state.cold.put(key,now);
                return false;
            }
            if (state.budget <= 0 || now - state.cold.get(key) < seconds * 20) return false;
            for (Object entry : list) if (!(entry instanceof Vector3ic)) return false;
            // Identical deletes to the native unload path. Never free a native handle here.
            for (Object entry : list) {
                Vector3ic q = (Vector3ic)entry;
                updates.add(VSGameUtilsKt.getVsCore().newDeleteTerrainUpdate(q.x(),q.y(),q.z()));
            }
            state.known.remove(pos);
            state.budget--;
            evicted++;
        }
        state.cold.remove(key);
        if (state.withheld.size() < 65536) state.withheld.add(key);
        skipped++;
        return true;
    }

    static void unload(ServerLevel level, ChunkPos pos) {
        var state = levels.get(level);
        if (state == null) return;
        state.withheld.remove(pos.toLong());
        state.cold.remove(pos.toLong());
    }

    // Use the exact same loader so the live map, unload queue and ahead terrain agree.
    static void activated(Object ship) {
        if (!hooked || levels.isEmpty() || ship == null) return;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isRunning()) return;
        if (!server.isSameThread()) { server.execute(() -> activated(ship)); return; }
        try {
            for (var entry : levels.entrySet()) {
                var level = entry.getKey();
                if (!VsPhysics.isShipInDimension(level,ship)) continue;
                var state = entry.getValue();
                var around = new LongOpenHashSet();
                if (!cover(around, VsPhysics.worldBounds(ship), VsPhysics.linearVelocity(ship).length(),
                        VSPhysicsSoftTuner.options.terrainVoxelMarginBlocks)) { state.active = null; continue; }
                if (state.active != null) {
                    var expanded = state.active.clone();
                    expanded.addAll(around);
                    state.active = expanded;
                }
                List<TerrainUpdate> updates = new ArrayList<>();
                var inserted = new ArrayList<ChunkPos>();
                try {
                    for (var it=around.iterator(); it.hasNext();) {
                        long key = it.nextLong();
                        int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
                        if (ShipyardBand.maybeShipyardChunk(x,z) || state.known.containsKey(new ChunkPos(key))) continue;
                        ChunkAccess chunk = level.getChunkSource().getChunkNow(x,z);
                        if (chunk != null) {
                            inserted.add(chunk.getPos());
                            load.invokeExact(level,chunk,updates);
                        }
                    }
                    if (!updates.isEmpty()) VSGameUtilsKt.getShipObjectWorld(level)
                            .addTerrainUpdates(VSGameUtilsKt.getDimensionId(level),updates);
                } catch (Throwable error) {
                    // Allow the ordinary loader to retry any batch that was not submitted.
                    for (var pos : inserted) state.known.remove(pos);
                    throw error;
                }
            }
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            failed = true;
            levels = Map.of();
            RadarAddonMod.LOGGER.warn("[vsphys] terrain refill unavailable, resuming native terrain",error);
        }
    }

    static String status() {
        int n = 0;
        for (var s : levels.values()) if (s.active != null) n += s.active.size();
        return "terrain=" + enabled() + " hook=" + hooked + " skipped=" + skipped + " refill=" + fed
                + " evicted=" + evicted + " coverage=" + n;
    }
    static void clear() { levels = Map.of(); skipped = fed = evicted = 0; }
}
