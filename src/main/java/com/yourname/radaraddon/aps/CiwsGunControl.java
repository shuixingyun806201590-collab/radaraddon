package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ECS 末层：把近距来袭分给本舰近防炮。扫描必须轻量（已加载 chunk + 短缓存）。
 */
public final class CiwsGunControl {

    private static final int SCAN_CHUNK_R = 3;
    private static final long CACHE_TTL_MS = 4000L;
    /** 同威胁最多两座炮同时打 */
    private static final int GUNS_PER_THREAT = 2;

    private static final Map<Long, CiwsGunCache> CACHE = new ConcurrentHashMap<>();

    private CiwsGunControl() {}

    public static void invalidateAround(BlockPos pos) {
        if (pos == null) return;
        CACHE.keySet().removeIf(k -> {
            BlockPos p = BlockPos.of(k);
            return p.closerThan(pos, 80);
        });
    }

    /**
     * ECS 扫描后调用。AUTO：包线内自动分配；SEMI：末端恐慌才开火；OFF：占住炮位不让本地乱打。
     */
    public static void dispatch(ServerLevel level, BlockPos ecsPos, ApsMode mode,
                                Iterable<ApsThreatHint> threats,
                                boolean engageHostileVs) {
        if (level == null || ecsPos == null) return;
        List<CiwsBlockEntity> guns = findGuns(level, ecsPos);
        if (guns.isEmpty()) return;

        for (CiwsBlockEntity g : guns) {
            g.applyEcsVsPolicy(engageHostileVs);
        }

        if (mode == ApsMode.OFF) {
            for (CiwsBlockEntity g : guns) g.notifyEcs(mode, null);
            return;
        }

        java.util.ArrayList<ApsThreatHint> ranked = new java.util.ArrayList<>();
        for (ApsThreatHint t : threats) {
            if (t == null || t.threatId() == null) continue;
            if (!inEnvelope(t, mode)) continue;
            ranked.add(t);
        }
        ranked.sort((a, b) -> {
            int ib = Boolean.compare(b.inboundToSelf(), a.inboundToSelf());
            if (ib != 0) return ib;
            double ta = a.ttiSec() < 0 ? 999 : a.ttiSec();
            double tb = b.ttiSec() < 0 ? 999 : b.ttiSec();
            return Double.compare(ta, tb);
        });

        java.util.HashSet<BlockPos> used = new java.util.HashSet<>();
        for (CiwsBlockEntity g : guns) {
            UUID keep = g.assignedThreat();
            if (keep != null && ranked.stream().anyMatch(h -> keep.equals(h.threatId()))) {
                g.notifyEcs(mode, keep);
                used.add(g.getBlockPos());
            }
        }

        for (ApsThreatHint t : ranked) {
            int assigned = 0;
            for (CiwsBlockEntity g : guns) {
                if (t.threatId().equals(g.assignedThreat())) assigned++;
            }
            while (assigned < GUNS_PER_THREAT) {
                CiwsBlockEntity best = nearestFree(level, guns, used, t);
                if (best == null) break;
                best.notifyEcs(mode, t.threatId());
                used.add(best.getBlockPos());
                assigned++;
            }
        }

        for (CiwsBlockEntity g : guns) {
            if (!used.contains(g.getBlockPos())) {
                g.notifyEcs(mode, null);
            }
        }
    }

    private static boolean inEnvelope(ApsThreatHint t, ApsMode mode) {
        double range = CombatRangeConfig.CIWS_RANGE;
        if (t.distance() > range) return false;
        if (mode == ApsMode.SEMI) {
            boolean panic = t.distance() < 90 || (t.ttiSec() >= 0 && t.ttiSec() < 3.5);
            return t.inboundToSelf() && panic;
        }
        return t.inboundToSelf() || (t.closing() && t.distance() < 120);
    }

    private static CiwsBlockEntity nearestFree(ServerLevel level, List<CiwsBlockEntity> guns,
                                               java.util.Set<BlockPos> used,
                                               ApsThreatHint t) {
        CiwsBlockEntity best = null;
        double bestD = Double.MAX_VALUE;
        Vec3 tp = t.pos();
        for (CiwsBlockEntity g : guns) {
            if (used.contains(g.getBlockPos())) continue;
            Vec3 gp = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(level, g.getBlockPos());
            double d = gp.distanceToSqr(tp);
            if (d < bestD) {
                bestD = d;
                best = g;
            }
        }
        return best;
    }

    private static List<CiwsBlockEntity> findGuns(ServerLevel level, BlockPos ecsPos) {
        List<BlockPos> cached = cachedPositions(level, ecsPos);
        List<CiwsBlockEntity> out = new ArrayList<>();
        for (BlockPos p : cached) {
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, p);
            if (be instanceof CiwsBlockEntity gun && !gun.isRemoved()) out.add(gun);
        }
        return out;
    }

    private static List<BlockPos> cachedPositions(ServerLevel level, BlockPos ecsPos) {
        long key = ecsPos.asLong();
        CiwsGunCache hit = CACHE.get(key);
        long now = System.currentTimeMillis();
        if (hit != null && now - hit.atMs() < CACHE_TTL_MS) {
            return hit.guns();
        }
        List<BlockPos> scanned = scanNearby(level, ecsPos);
        List<BlockPos> frozen = Collections.unmodifiableList(new ArrayList<>(scanned));
        CACHE.put(key, new CiwsGunCache(frozen, now));
        if (CACHE.size() > 64) {
            CACHE.keySet().stream().limit(16).forEach(CACHE::remove);
        }
        return frozen;
    }

    private static List<BlockPos> scanNearby(ServerLevel level, BlockPos ecsPos) {
        List<BlockPos> out = new ArrayList<>();
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, ecsPos);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        int pcx = ecsPos.getX() >> 4;
        int pcz = ecsPos.getZ() >> 4;
        for (int dx = -SCAN_CHUNK_R; dx <= SCAN_CHUNK_R; dx++) {
            for (int dz = -SCAN_CHUNK_R; dz <= SCAN_CHUNK_R; dz++) {
                int cx = pcx + dx;
                int cz = pcz + dz;
                if (!level.getChunkSource().hasChunk(cx, cz)) continue;
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof CiwsBlockEntity)) continue;
                    BlockPos bp = be.getBlockPos();
                    if (shipId != 0) {
                        Object s2 = VS2ReflectionHelper.getShipManagingPos(level, bp);
                        if (s2 != null && VS2ReflectionHelper.getShipId(s2) != shipId) continue;
                    } else if (bp.distSqr(ecsPos) > 72 * 72) {
                        continue;
                    }
                    out.add(bp.immutable());
                }
            }
        }
        return out;
    }
}
