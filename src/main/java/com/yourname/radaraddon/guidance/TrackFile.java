package com.yourname.radaraddon.guidance;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 全局航迹库：雷达/吊舱写入，导弹只认 trackId。
 */
public final class TrackFile {

    private static final AtomicLong NEXT_ID = new AtomicLong(1);
    private static final Map<ResourceKey<Level>, Map<Long, TrackFileSnap>> BY_DIM = new ConcurrentHashMap<>();
    /** shipId → trackId（同维最近一条） */
    private static final Map<ResourceKey<Level>, Map<Long, Long>> SHIP_INDEX = new ConcurrentHashMap<>();
    private static final Set<Long> DIRTY = ConcurrentHashMap.newKeySet();

    private TrackFile() {}

    public static long nextId() {
        return NEXT_ID.getAndIncrement();
    }

    public static TrackFileSnap upsertShip(ServerLevel level, long shipId, TrackFileSource source,
                                   Vec3 pos, Vec3 vel, double dx, double dy, double dz,
                                   @Nullable BlockPos emitter, boolean radiating, boolean illuminated) {
        if (level == null || shipId == 0L || pos == null) return null;
        var dim = level.dimension();
        Map<Long, Long> shipMap = SHIP_INDEX.computeIfAbsent(dim, k -> new ConcurrentHashMap<>());
        Long existing = shipMap.get(shipId);
        long tid = existing != null ? existing : nextId();
        TrackFileSnap t = new TrackFileSnap(tid, shipId, source,
                pos, vel != null ? vel : Vec3.ZERO, dx, dy, dz,
                emitter, radiating, illuminated, level.getGameTime(), dim);
        BY_DIM.computeIfAbsent(dim, k -> new ConcurrentHashMap<>()).put(tid, t);
        shipMap.put(shipId, tid);
        DIRTY.add(tid);
        return t;
    }

    public static TrackFileSnap put(TrackFileSnap track) {
        if (track == null) return null;
        BY_DIM.computeIfAbsent(track.dimension(), k -> new ConcurrentHashMap<>()).put(track.trackId(), track);
        if (track.shipId() != 0L) {
            SHIP_INDEX.computeIfAbsent(track.dimension(), k -> new ConcurrentHashMap<>())
                    .put(track.shipId(), track.trackId());
        }
        DIRTY.add(track.trackId());
        return track;
    }

    public static Optional<TrackFileSnap> get(ServerLevel level, long trackId) {
        if (level == null || trackId == 0L) return Optional.empty();
        Map<Long, TrackFileSnap> m = BY_DIM.get(level.dimension());
        return m == null ? Optional.empty() : Optional.ofNullable(m.get(trackId));
    }

    public static Optional<TrackFileSnap> byShip(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return Optional.empty();
        Map<Long, Long> idx = SHIP_INDEX.get(level.dimension());
        if (idx == null) return Optional.empty();
        Long tid = idx.get(shipId);
        return tid == null ? Optional.empty() : get(level, tid);
    }

    public static void touchKinematics(ServerLevel level, long trackId, Vec3 pos, Vec3 vel,
                                       double dx, double dy, double dz) {
        get(level, trackId).ifPresent(t -> put(t.withKinematics(
                pos, vel != null ? vel : Vec3.ZERO, dx, dy, dz, level.getGameTime())));
    }

    public static Set<Long> drainDirty() {
        Set<Long> out = Set.copyOf(DIRTY);
        DIRTY.clear();
        return out;
    }

    public static Collection<Long> referencedShipIds(ServerLevel level) {
        Map<Long, TrackFileSnap> m = BY_DIM.get(level.dimension());
        if (m == null || m.isEmpty()) return Set.of();
        Set<Long> ships = ConcurrentHashMap.newKeySet();
        for (TrackFileSnap t : m.values()) {
            if (t.shipId() != 0L) ships.add(t.shipId());
        }
        return ships;
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        BY_DIM.remove(dim);
        SHIP_INDEX.remove(dim);
    }

    public static void removeStale(ServerLevel level, long maxAgeTicks) {
        Map<Long, TrackFileSnap> m = BY_DIM.get(level.dimension());
        if (m == null) return;
        long now = level.getGameTime();
        m.entrySet().removeIf(e -> {
            TrackFileSnap t = e.getValue();
            if (now - t.lastUpdateGameTime() <= maxAgeTicks) return false;
            Map<Long, Long> idx = SHIP_INDEX.get(level.dimension());
            if (idx != null) idx.remove(t.shipId(), t.trackId());
            DIRTY.remove(t.trackId());
            return true;
        });
    }

    /** 导弹 NBT 键 */
    public static final String NBT_TRACK_ID = "radaraddon_track_id";
}
