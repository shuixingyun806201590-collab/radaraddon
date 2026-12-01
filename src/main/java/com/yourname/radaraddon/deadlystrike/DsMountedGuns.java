package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationMenu;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Physical RCWS/pod ammunition only. Decorative TAOV barrels do not supply CBC rounds. */
public final class DsMountedGuns {
    private static boolean nativeResolved;
    private static boolean nativeUnavailable;
    private static DsPhysicalGunProvider nativeProvider;
    private DsMountedGuns() {}

    private static DsPhysicalGunProvider nativeGuns() {
        if (nativeResolved) return nativeProvider;
        nativeResolved = true;
        boolean found = false;
        try {
            ClassLoader loader = DsMountedGuns.class.getClassLoader();
            Class.forName("com.verr1.taov.blocks.gun.single.GunBlockEntity", false, loader);
            found = true;
            nativeProvider = (DsPhysicalGunProvider)Class.forName("com.yourname.radaraddon.deadlystrike.DsTaovGuns", true, loader)
                    .getConstructor().newInstance();
        } catch (ClassNotFoundException absentOptionalMod) {
            nativeUnavailable = found;
            return null;
        } catch (ReflectiveOperationException | LinkageError unavailableProvider) {
            nativeUnavailable = true;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Physical TAOV gun provider unavailable; no ammunition inferred", unavailableProvider);
        }
        return nativeProvider;
    }

    /** Why the last native gun asked to fire did not (DsTaovGuns; campaign gunship gun-run log). Server thread. */
    public static volatile String lastMiss = "";

    /** Tops every native gun magazine on the hull up to min rounds (campaign gunships, DsTaovGuns.stockMagazine); rounds put in. */
    public static int stock(ServerLevel level, Object ship, int min) {
        DsPhysicalGunProvider nativeGuns = nativeGuns();
        var observed = stations(level, ship);
        if (nativeGuns == null || observed == null) return 0;
        int added = 0;
        for (BlockEntity block : observed) if (nativeGuns.recognizes(block)) added += nativeGuns.stock(block, min);
        return added;
    }

    /** Native guns on the hull (diagnostics). */
    public static int guns(ServerLevel level, Object ship) {
        DsPhysicalGunProvider nativeGuns = nativeGuns();
        var observed = stations(level, ship);
        if (observed == null) return -1;
        int n = 0;
        for (BlockEntity block : observed) if (block instanceof RcwsStationBlockEntity || nativeGuns != null && nativeGuns.recognizes(block)) n++;
        return n;
    }

    public static int ammunition(ServerLevel level, Object ship) {
        int rounds = 0;
        var observed = stations(level, ship);
        if (observed == null) return -1;
        DsPhysicalGunProvider nativeGuns = nativeGuns();
        // 只有真的看到读不了的炮位才算“未知”；船上没有 TAOV 炮时 provider 缺失不影响结果（0 而非 -1）。
        java.util.Set<Object> counted = new java.util.HashSet<>(); boolean unknown = false;
        for (BlockEntity block : observed) {
            if (block instanceof RcwsStationBlockEntity station) rounds += station.gunAmmo();
            else {
                Object store = nativeGuns == null ? null : nativeGuns.store(block);
                if (store == null) unknown = true;
                else if (counted.add(store)) rounds += Math.max(0, nativeGuns.rounds(store));
            }
        }
        return rounds > 0 ? rounds : unknown ? -1 : 0;
    }

    public static int fire(ServerLevel level, Object ship, long host, Vec3 aim) { return fire(level, ship, host, aim, 0.99); }

    /** As {@link #fire}, native (TAOV) guns firing anywhere inside acos(minDot) of their line (DsTaovGuns.fire). */
    public static int fire(ServerLevel level, Object ship, long host, Vec3 aim, double minDot) {
        if (level == null || ship == null || host <= 0 || aim == null
                || !Double.isFinite(aim.x) || !Double.isFinite(aim.y) || !Double.isFinite(aim.z)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || com.yourname.radaraddon.bench.BenchAcmGate.holdWeapons(host)) return 0;
        int fired = 0;
        DsPhysicalGunProvider nativeGuns = nativeGuns();
        var observed = stations(level, ship);
        if (observed == null) return 0;
        for (BlockEntity block : observed) {
            if (nativeGuns != null && nativeGuns.recognizes(block)) {
                DsLaunchContext.begin(0L, false, host);
                try { fired += nativeGuns.launch(block, ship, host, aim, minDot); } finally { DsLaunchContext.end(); }
                continue;
            }
            if (!(block instanceof RcwsStationBlockEntity station)) continue;
            if (station.gunAmmo() <= 0 || !(station.getLevel() instanceof ServerLevel yard)) continue;
            // Manual control retains ownership of the station.
            boolean occupied = com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(yard,station.getBlockPos())
                || level.getServer().getPlayerList().getPlayers().stream().anyMatch(p ->
                    p.containerMenu instanceof RcwsStationMenu menu && menu.pos().equals(station.getBlockPos()));
            if (occupied) continue;
            Vec3 muzzle = station.worldMuzzle();
            if (muzzle == null) continue;
            Vec3 want = aim.subtract(muzzle);
            double range = station.heavy() ? com.yourname.radaraddon.rcws.GunPodBallistics.RANGE
                    : com.yourname.radaraddon.rcws.RcwsBallistics.MG.rangeBlocks();
            if (want.lengthSqr() < 1 || want.lengthSqr() > range * range) continue;
            Vec3 dir = want.normalize();
            if (station.heavy()) {
                // GP-1: CBC rounds drop, drag and carry the hull's velocity; aim the barrel where they meet the point.
                Vec3 own = com.yourname.radaraddon.rcws.GunPodCbc.shipVelPerTick(ship, muzzle);
                var bore = com.yourname.radaraddon.rcws.GunPodBallistics.aim(
                        new com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d(muzzle.x, muzzle.y, muzzle.z),
                        new com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d(aim.x, aim.y, aim.z),
                        new com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d(own.x, own.y, own.z));
                if (bore == null) continue;
                dir = new Vec3(bore.x(), bore.y(), bore.z());
            }
            station.aimWorld(yard, (float)Math.toDegrees(Math.atan2(-dir.x, dir.z)),
                    (float)Math.toDegrees(Math.asin(-dir.y)), false);
            Vec3 actual = station.worldLook();
            if (actual == null || actual.normalize().dot(dir) < 0.995) continue;
            WorldShipRayHit hit = WorldShipRayClip.clip(level, muzzle, aim, host);
            if (hit != null && hit.shipId() > 0 && (hit.shipId() == host
                    || IffRegistry.isFriend(level, host, hit.shipId())
                    || TaovAllyIff.isSameTeamOrAlly(level, host, hit.shipId()))) continue;
            int before = station.gunAmmo();
            DsLaunchContext.begin(0L, false, host);
            try { station.fireGun(yard, null); } finally { DsLaunchContext.end(); }
            // Stock is deducted only once the round is admitted (MG logical round / GP-1 CBC cannon entity).
            fired += Math.max(0, before - station.gunAmmo());
        }
        return fired;
    }

    private static List<BlockEntity> stations(ServerLevel level, Object ship) {
        List<BlockEntity> result = new ArrayList<>();
        if (level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        AABB box = VS2ReflectionHelper.getShipyardAABB(ship);
        if (box == null) return null;
        if (!Double.isFinite(box.minX) || !Double.isFinite(box.maxX) || !Double.isFinite(box.minZ)
                || !Double.isFinite(box.maxZ)) return null;
        long chunksX = ((long)Math.floor(box.maxX) >> 4) - ((long)Math.floor(box.minX) >> 4) + 1;
        long chunksZ = ((long)Math.floor(box.maxZ) >> 4) - ((long)Math.floor(box.minZ) >> 4) + 1;
        if (chunksX <= 0 || chunksZ <= 0 || chunksX > 64 || chunksZ > 64 || chunksX * chunksZ > 64) return null;
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        if (yard == null) yard = level;
        long host = VS2ReflectionHelper.getShipId(ship);
        if (host <= 0) return null;
        ServerLevel scan = yard;
        DsPhysicalGunProvider nativeGuns = nativeGuns();
        ExistingBlockEntities.forEachBox(yard, (int)Math.floor(box.minX), (int)Math.floor(box.minY),
                (int)Math.floor(box.minZ), (int)Math.ceil(box.maxX), (int)Math.ceil(box.maxY),
                (int)Math.ceil(box.maxZ), be -> {
                    if (result.size() < 16 && (be instanceof RcwsStationBlockEntity || nativeGuns != null && nativeGuns.recognizes(be))
                            && VS2ReflectionHelper.getShipId(VS2ReflectionHelper.getShipManagingPos(scan, be.getBlockPos())) == host)
                        result.add(be);
                });
        return result;
    }
}
