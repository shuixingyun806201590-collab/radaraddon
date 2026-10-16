package com.yourname.radaraddon.eo;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Saved terrain preparation uses Minecraft's existing async IO worker; no tickets or generation.
 * Missing/old-format chunks remain UNKNOWN. Main thread polls only completed reads. */
public final class OpticalTerrainCache {
    private static final int MAX_CACHE = 2048, MAX_PENDING = 512, MAX_INFLIGHT = 12;
    /** Saved terrain does not change while unloaded (loads and edits invalidate it); refresh rarely, never drop. */
    private static final long REFRESH_TICKS = 6000;
    private static final Map<ServerLevel, OpticalTerrainCache> LEVELS = new IdentityHashMap<>();
    private final LinkedHashMap<Long, OpticalChunkData> cache = new LinkedHashMap<>(64, .75f, true);
    private final Map<Long, Long> absent = new HashMap<>();
    private final ArrayDeque<Long> waiting = new ArrayDeque<>();
    private final Set<Long> queued = new HashSet<>();
    private final Map<Long, CompletableFuture<Optional<CompoundTag>>> reading = new LinkedHashMap<>();
    private long serviced = Long.MIN_VALUE;
    private OpticalTerrainCache() {}
    static OpticalTerrainCache get(ServerLevel level) { return LEVELS.computeIfAbsent(level, unused -> new OpticalTerrainCache()); }
    public static void tick(ServerLevel level) { OpticalTerrainCache c = LEVELS.get(level); if (c != null) c.service(level); }
    public static void clear(ServerLevel level) { LEVELS.remove(level); }
    public static void clearAll() { LEVELS.clear(); }
    public static void invalidate(ServerLevel level, int x, int z) {
        OpticalTerrainCache c = LEVELS.get(level); if (c == null) return;
        long key = ChunkPos.asLong(x, z); c.cache.remove(key); c.absent.remove(key);
        // Any in-flight older read is discarded, never substituted after an edit/load.
        c.reading.remove(key); c.queued.remove(key); c.waiting.remove(key);
    }
    public static void prepare(ServerLevel level, Vec3 a, Vec3 b) {
        OpticalTerrainCache c = get(level); c.service(level);
        double distance = a.distanceTo(b);
        int steps = Math.max(1, (int) Math.ceil(distance / 8));
        for (int i = 0; i <= steps; i++) {
            Vec3 p = a.lerp(b, i / (double) steps);
            c.request(level, ((int)Math.floor(p.x)) >> 4, ((int)Math.floor(p.z)) >> 4);
        }
    }
    static BlockState state(ServerLevel level, BlockPos pos) {
        if (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight())
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) return chunk.getBlockState(pos);
        OpticalTerrainCache c = get(level);
        long key = ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        OpticalChunkData data = c.cache.get(key);
        if (data == null || level.getGameTime() - data.tick > REFRESH_TICKS) c.request(level, pos.getX() >> 4, pos.getZ() >> 4);
        // Old data keeps answering while the refresh is read: a dropped entry made long tracks blink to MEMORY.
        return data == null ? null : data.get(pos);
    }
    private void request(ServerLevel level, int x, int z) {
        if (level.getChunkSource().getChunkNow(x, z) != null) return;
        long key = ChunkPos.asLong(x, z), now = level.getGameTime();
        OpticalChunkData data = cache.get(key);
        if (data != null && now - data.tick <= REFRESH_TICKS) return;
        Long retry = absent.get(key);
        if (retry != null && now < retry) return;
        if (queued.size() >= MAX_PENDING || reading.containsKey(key) || !queued.add(key)) return;
        waiting.add(key);
    }
    private void service(ServerLevel level) {
        long now = level.getGameTime(); if (serviced == now) return; serviced = now;
        var it = reading.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next(); if (!entry.getValue().isDone()) continue;
            long key = entry.getKey(); it.remove(); queued.remove(key);
            try {
                Optional<CompoundTag> nbt = entry.getValue().getNow(Optional.empty());
                if (nbt.isPresent()) {
                    ChunkPos expected = new ChunkPos(key); CompoundTag tag = nbt.get();
                    if (!tag.contains("xPos") || !tag.contains("zPos") || tag.getInt("xPos") != expected.x || tag.getInt("zPos") != expected.z)
                        throw new IllegalArgumentException("Saved terrain coordinate mismatch");
                    cache.put(key, new OpticalChunkData(tag, now));
                }
                else absent.put(key, now + 100);
            } catch (RuntimeException ex) { absent.put(key, now + 100); }
        }
        while (cache.size() > MAX_CACHE) cache.remove(cache.keySet().iterator().next());
        absent.entrySet().removeIf(e -> e.getValue() <= now);
        while (absent.size() > MAX_CACHE) absent.remove(absent.keySet().iterator().next());
        while (reading.size() < MAX_INFLIGHT && !waiting.isEmpty()) {
            long key = waiting.removeFirst(); ChunkPos p = new ChunkPos(key);
            if (level.getChunkSource().getChunkNow(p.x, p.z) != null) { queued.remove(key); continue; }
            reading.put(key, level.getChunkSource().chunkMap.read(p));
        }
    }
}
