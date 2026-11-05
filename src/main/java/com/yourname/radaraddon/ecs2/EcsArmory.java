package com.yourname.radaraddon.ecs2;

import com.yourname.radaraddon.aps.ApsCellStatus;
import com.yourname.radaraddon.aps.ApsFireControl;
import com.yourname.radaraddon.aps.CiwsGunControl;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The console's controlled weapons: same radius and ship rule as the VLS / CIWS scans (already loaded
 * chunks within 3 of the console, same VS ship, or 72 blocks on land), cached 4 s. Never loads a chunk.
 */
public final class EcsArmory {
    private static final int SCAN_CHUNK_R = 3;
    private static final long CACHE_TTL_MS = 4000L;
    private static final int MAX_EACH = 12;
    private static final Map<String, EcsArmoryCache> CACHE = new ConcurrentHashMap<>();

    private EcsArmory() {}

    private static String key(ServerLevel level, BlockPos console) {
        return level.dimension().location() + "|" + console.getX() + "," + console.getY() + "," + console.getZ();
    }

    public static void invalidate(ServerLevel level, BlockPos console) {
        if (level != null && console != null) CACHE.remove(key(level, console));
    }

    public static void clearAll() {
        CACHE.clear();
    }

    /** Stable order: VLS cells, fleet launchers, anti-missile boxes / SeaRAM, CIWS, RCWS; at most {@link EcsShooterState#MAX}. */
    public static List<EcsShooter> find(ServerLevel level, BlockPos console) {
        List<EcsShooter> out = new ArrayList<>();
        for (ApsCellStatus c : ApsFireControl.findReadyCells(level, console)) {
            if (out.size() >= MAX_EACH) break;
            out.add(new EcsVlsShooter(c));
        }
        EcsArmoryCache cache = positions(level, console);
        for (BlockPos p : cache.fleet()) {
            if (ExistingBlockEntities.get(level, p) instanceof FleetLauncherBlockEntity f && EcsFleetShooter.controllable(f))
                out.add(new EcsFleetShooter(f));
        }
        // ART-INT-1 anti-missile launchers (kind VLS pool): Sea Sparrow boxes placed or on CBC mounts, then SeaRAM turrets.
        for (BlockPos p : cache.fleet()) {
            if (ExistingBlockEntities.get(level, p) instanceof FleetLauncherBlockEntity f && EcsAmFleetShooter.controllable(f))
                out.add(new EcsAmFleetShooter(f, null, p, p));
        }
        EcsAmMounts.collect(level, console, out, MAX_EACH);
        for (BlockPos p : cache.ram()) {
            if (ExistingBlockEntities.get(level, p) instanceof com.yourname.radaraddon.antimissile.SeaRamBlockEntity r
                    && EcsSeaRamShooter.controllable(r)) out.add(new EcsSeaRamShooter(r, console));
        }
        // LZ-1 beam point-defence turrets (kind VLS pool, after SeaRAM).
        for (BlockPos p : cache.beam()) {
            if (ExistingBlockEntities.get(level, p) instanceof com.yourname.radaraddon.beampd.BeamPdBlockEntity b
                    && EcsBeamPdShooter.controllable(b)) out.add(new EcsBeamPdShooter(b, console));
        }
        for (CiwsBlockEntity g : CiwsGunControl.guns(level, console)) out.add(new EcsCiwsShooter(g));
        for (BlockPos p : cache.rcws()) {
            if (ExistingBlockEntities.get(level, p) instanceof RcwsStationBlockEntity r && EcsRcwsShooter.controllable(r))
                out.add(new EcsRcwsShooter(r));
        }
        return out.size() > EcsShooterState.MAX ? List.copyOf(out.subList(0, EcsShooterState.MAX)) : out;
    }

    private static EcsArmoryCache positions(ServerLevel level, BlockPos console) {
        String k = key(level, console);
        long now = System.currentTimeMillis();
        EcsArmoryCache hit = CACHE.get(k);
        if (hit != null && now - hit.atMs() < CACHE_TTL_MS) return hit;
        List<BlockPos> fleet = new ArrayList<>(), rcws = new ArrayList<>(), ram = new ArrayList<>(), beam = new ArrayList<>();
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, console);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        int pcx = console.getX() >> 4, pcz = console.getZ() >> 4;
        for (int dx = -SCAN_CHUNK_R; dx <= SCAN_CHUNK_R; dx++) {
            for (int dz = -SCAN_CHUNK_R; dz <= SCAN_CHUNK_R; dz++) {
                if (!level.getChunkSource().hasChunk(pcx + dx, pcz + dz)) continue;
                var chunk = level.getChunkSource().getChunkNow(pcx + dx, pcz + dz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    boolean f = be instanceof FleetLauncherBlockEntity, r = be instanceof RcwsStationBlockEntity;
                    boolean a = be instanceof com.yourname.radaraddon.antimissile.SeaRamBlockEntity;
                    boolean z = be instanceof com.yourname.radaraddon.beampd.BeamPdBlockEntity;
                    if (!f && !r && !a && !z) continue;
                    BlockPos bp = be.getBlockPos();
                    if (shipId != 0) {
                        Object s2 = VS2ReflectionHelper.getShipManagingPos(level, bp);
                        if (s2 == null || VS2ReflectionHelper.getShipId(s2) != shipId) continue;
                    } else if (bp.distSqr(console) > 72 * 72) {
                        continue;
                    }
                    if (f && fleet.size() < MAX_EACH) fleet.add(bp.immutable());
                    if (r && rcws.size() < MAX_EACH) rcws.add(bp.immutable());
                    if (a && ram.size() < MAX_EACH) ram.add(bp.immutable());
                    if (z && beam.size() < MAX_EACH) beam.add(bp.immutable());
                }
            }
        }
        EcsArmoryCache fresh = new EcsArmoryCache(Collections.unmodifiableList(fleet), Collections.unmodifiableList(rcws),
                Collections.unmodifiableList(ram), Collections.unmodifiableList(beam), now);
        CACHE.put(k, fresh);
        if (CACHE.size() > 128) CACHE.keySet().stream().limit(32).toList().forEach(CACHE::remove);
        return fresh;
    }
}
