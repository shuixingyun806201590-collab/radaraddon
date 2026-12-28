package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 正在辐射的雷达索引（搜索 / 火控 / 机载），供反辐射自寻与 HOJ。
 * 键是控制台（多雷达可共用一面碟），{@link RadiatingEmitterEntry#rfBlock} 才是 RF 原点。
 */
public final class RadiatingEmitterIndex {

    private static final Map<ResourceKey<Level>, Map<BlockPos, RadiatingEmitterEntry>> BY_DIM = new ConcurrentHashMap<>();

    private RadiatingEmitterIndex() {}

    public static void upsert(ServerLevel level, BlockPos pos, long shipId, RadiatingEmitterKind kind, boolean radiating) {
        upsert(level, pos, shipId, kind, radiating, pos);
    }

    public static void upsert(ServerLevel level, BlockPos pos, long shipId, RadiatingEmitterKind kind, boolean radiating,
                              @Nullable BlockPos rfBlock) {
        if (level == null || pos == null) return;
        BlockPos key = pos.immutable();
        Map<BlockPos, RadiatingEmitterEntry> map = BY_DIM.computeIfAbsent(level.dimension(), d -> new ConcurrentHashMap<>());
        if (!radiating || rfBlock == null) {
            if (map.remove(key) != null) EmitterWatch.invalidate(level, key);
            return;
        }
        long sid = shipId;
        if (sid == 0L) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, rfBlock);
            if (ship == null) ship = VS2ReflectionHelper.getShipManagingPos(level, key);
            if (ship != null) sid = VS2ReflectionHelper.getShipId(ship);
        }
        if (map.put(key, new RadiatingEmitterEntry(key, sid, kind, rfBlock.immutable())) == null)
            EmitterWatch.invalidate(level, key);
    }

    public static void remove(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        Map<BlockPos, RadiatingEmitterEntry> map = BY_DIM.get(level.dimension());
        if (map != null && map.remove(pos.immutable()) != null) EmitterWatch.invalidate(level, pos);
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        if (dim != null) BY_DIM.remove(dim);
    }

    public static Map<BlockPos, RadiatingEmitterEntry> all(ServerLevel level) {
        if (level == null) return Collections.emptyMap();
        return BY_DIM.getOrDefault(level.dimension(), Collections.emptyMap());
    }

    public static boolean shipHasRadiating(ServerLevel level, long shipId) {
        if (level == null || shipId == 0L) return false;
        for (RadiatingEmitterEntry e : all(level).values()) {
            if (e.shipId() == shipId) return true;
        }
        return false;
    }

    /** 同舰任意仍辐射源（优先搜索，其次火控/机载）。 */
    @Nullable
    public static BlockPos findAlternateOnShip(ServerLevel level, long shipId, @Nullable BlockPos exclude) {
        if (level == null || shipId == 0L) return null;
        BlockPos search = null;
        BlockPos other = null;
        for (RadiatingEmitterEntry e : all(level).values()) {
            if (e.shipId() != shipId) continue;
            if (exclude != null && exclude.equals(e.pos())) continue;
            if (e.kind() == RadiatingEmitterKind.SEARCH || e.kind() == RadiatingEmitterKind.JAMMER) {
                search = e.pos();
                break;
            }
            if (other == null) other = e.pos();
        }
        return search != null ? search : other;
    }

    public static Vec3 worldPos(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return Vec3.ZERO;
        RadiatingEmitterEntry e = all(level).get(pos.immutable());
        BlockPos rf = e != null ? e.rf() : pos;
        return VsShipCache.getBlockWorldPos(level, rf);
    }
}
