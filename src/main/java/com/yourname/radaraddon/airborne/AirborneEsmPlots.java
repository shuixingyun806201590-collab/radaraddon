package com.yourname.radaraddon.airborne;

import com.yourname.radaraddon.block.entity.AIESMBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.guidance.RadiatingEmitterEntry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.network.AirborneEsmPlotPacket;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.network.AirborneEsmPlotSnap;

/** 同船 ESM 开机后，把正在扫描的辐射源编成 GPS 雷达图。 */
public final class AirborneEsmPlots {

    public static final int MAX_PLOTS = 24;
    private static final int MAX_CHUNK_RADIUS = 12;
    private static final long ESM_TTL_MS = 2500L;

    private static final ConcurrentHashMap<Long, long[]> ESM_CACHE = new ConcurrentHashMap<>();

    private AirborneEsmPlots() {}

    public static boolean hasPoweredEsm(Level level, BlockPos podPos) {
        if (level == null || podPos == null) return false;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, podPos);
        if (ship == null) ship = com.yourname.radaraddon.vs2.VSCompat.getShipAt(level, podPos);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        long key = shipId != 0L ? shipId : podPos.asLong();
        long now = System.currentTimeMillis();
        long[] cached = ESM_CACHE.get(key);
        if (cached != null && now - cached[1] < ESM_TTL_MS) return cached[0] != 0L;

        boolean found = scanEsm(level, podPos, ship, shipId);
        ESM_CACHE.put(key, new long[] { found ? 1L : 0L, now });
        return found;
    }

    public static List<AirborneEsmPlotSnap> collect(ServerLevel sl, BlockPos fcrPos) {
        List<AirborneEsmPlotSnap> out = new ArrayList<>();
        if (sl == null || fcrPos == null) return out;
        if (!hasPoweredEsm(sl, fcrPos)) return out;
        Vec3 origin = VsShipCache.getRadarWorldPos(sl, fcrPos);
        long own = ScanContext.ownShipId(sl, fcrPos);
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e == null) continue;
            if (own != 0L && e.shipId() == own) continue;
            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, e.rf());
            if (wp == null || wp.lengthSqr() < 1) continue;
            double dist = wp.distanceTo(origin);
            float hear = hearRange(e.kind());
            if (dist < 8.0 || dist > hear) continue;
            byte kind = switch (e.kind()) {
                case SEARCH, JAMMER -> 0;
                case TRACKING -> 1;
                case AIRBORNE -> 2;
            };
            out.add(new AirborneEsmPlotSnap(
                    wp.x, wp.y, wp.z, scanRadius(sl, e), kind, e.shipId()));
        }
        out.sort(Comparator.comparingDouble(p -> {
            double dx = p.x() - origin.x;
            double dz = p.z() - origin.z;
            return dx * dx + dz * dz;
        }));
        if (out.size() > MAX_PLOTS) {
            return new ArrayList<>(out.subList(0, MAX_PLOTS));
        }
        return out;
    }

    @Nullable
    public static RadiatingEmitterEntry nearestEmitter(ServerLevel sl, Vec3 point, long shipId) {
        if (sl == null || point == null) return null;
        RadiatingEmitterEntry best = null;
        double bestD = 48.0 * 48.0;
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (e == null) continue;
            if (shipId != 0L && e.shipId() != 0L && e.shipId() != shipId) continue;
            Vec3 wp = RadiatingEmitterIndex.worldPos(sl, e.rf());
            double d = wp.distanceToSqr(point);
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    public static void refreshArmAim(ServerLevel sl, AirbornePgMission.Leg l) {
        if (sl == null || l == null) return;
        RadiatingEmitterEntry hit = null;
        if (l.emitter != null) {
            hit = RadiatingEmitterIndex.all(sl).get(l.emitter.immutable());
        }
        if (hit == null && l.shipId != 0L) {
            BlockPos alt = RadiatingEmitterIndex.findAlternateOnShip(sl, l.shipId, l.emitter);
            if (alt != null) hit = RadiatingEmitterIndex.all(sl).get(alt.immutable());
        }
        if (hit == null && l.aim != null && l.aim.lengthSqr() > 1) {
            hit = nearestEmitter(sl, l.aim, l.shipId);
        }
        if (hit == null) return;
        l.emitter = hit.pos().immutable();
        if (hit.shipId() != 0L) l.shipId = hit.shipId();
        l.aim = RadiatingEmitterIndex.worldPos(sl, hit.rf());
    }

    private static float hearRange(RadiatingEmitterKind kind) {
        if (kind == RadiatingEmitterKind.TRACKING || kind == RadiatingEmitterKind.JAMMER) {
            return CombatRangeConfig.ESM_FCR;
        }
        return CombatRangeConfig.ESM_SEARCH_RADAR;
    }

    private static float scanRadius(ServerLevel sl, RadiatingEmitterEntry e) {
        BlockEntity be = sl.getBlockEntity(e.pos());
        if (be instanceof SearchRadarBlockEntity sr) {
            return Math.max(80f, sr.getSearchRadius());
        }
        if (be instanceof TrackingRadarBlockEntity) {
            return CombatRangeConfig.FCR_LOCK_MAX;
        }
        if (be instanceof AirborneRadarBlockEntity) {
            return CombatRangeConfig.AIRBORNE_SEARCH;
        }
        return switch (e.kind()) {
            case TRACKING -> CombatRangeConfig.ESM_FCR;
            case AIRBORNE -> CombatRangeConfig.AIRBORNE_SEARCH;
            case JAMMER -> CombatRangeConfig.ESM_FCR;
            default -> CombatRangeConfig.ESM_SEARCH_RADAR;
        };
    }

    private static boolean scanEsm(Level level, BlockPos podPos, Object ship, long shipId) {
        AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
        int pcx = podPos.getX() >> 4;
        int pcz = podPos.getZ() >> 4;
        int cx0;
        int cz0;
        int cx1;
        int cz1;
        boolean requireShip = shipId != 0L;
        if (yard != null && Double.isFinite(yard.minX) && Double.isFinite(yard.maxX)
                && Double.isFinite(yard.minZ) && Double.isFinite(yard.maxZ)) {
            cx0 = Math.max((int) Math.floor(yard.minX) >> 4, pcx - MAX_CHUNK_RADIUS);
            cz0 = Math.max((int) Math.floor(yard.minZ) >> 4, pcz - MAX_CHUNK_RADIUS);
            cx1 = Math.min((int) Math.floor(yard.maxX) >> 4, pcx + MAX_CHUNK_RADIUS);
            cz1 = Math.min((int) Math.floor(yard.maxZ) >> 4, pcz + MAX_CHUNK_RADIUS);
        } else {
            int r = 6;
            cx0 = pcx - r;
            cz0 = pcz - r;
            cx1 = pcx + r;
            cz1 = pcz + r;
            requireShip = false;
        }
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, cx, cz);
                if (chunk == null) continue;
                var bes = chunk.getBlockEntities();
                if (bes == null || bes.isEmpty()) continue;
                for (var e : bes.entrySet()) {
                    BlockEntity be = e.getValue();
                    if (!isPoweredEsm(be)) continue;
                    BlockPos pos = e.getKey();
                    if (requireShip) {
                        Object at = VS2ReflectionHelper.getShipManagingPos(level, pos);
                        if (at == null || VS2ReflectionHelper.getShipId(at) != shipId) continue;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPoweredEsm(BlockEntity be) {
        if (be instanceof ESMBlockEntity esm) return esm.isPowered();
        if (be instanceof AIESMBlockEntity ai) return ai.isPowered();
        return false;
    }
}
