package com.yourname.radaraddon;

import com.yourname.radaraddon.carrier.GhostAircraftRegistry;
import com.yourname.radaraddon.network.FcrSaContact;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 火控态势：本舰艏向、队列接触、打向锁定舰的来袭弹（不含本火控已跟踪弹药）。
 */
public final class FcrSaSync {

    public static final int MAX_QUEUE = 12;
    public static final int MAX_INBOUND = 8;

    private FcrSaSync() {}

    public static Vec3 radarOrigin(ServerLevel sl, BlockPos radarPos) {
        var ant = com.yourname.radaraddon.radar.AntennaIndex.findForConsole(sl, radarPos);
        if (ant != null) return VsShipCache.getBlockWorldPos(sl, ant.getBlockPos());
        return VsShipCache.getRadarWorldPos(sl, radarPos);
    }

    public static Vec3 rel(Vec3 origin, Vec3 world) {
        if (origin == null || world == null) return Vec3.ZERO;
        return world.subtract(origin);
    }

    /** PPI 坐标系艏向：0=东/+X，90=南/+Z。 */
    public static float ownHeadingDeg(ServerLevel sl, BlockPos radarPos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, radarPos);
        if (ship == null) return 90f;
        Vec3 f = VS2ReflectionHelper.getShipForward(ship);
        if (f == null) return 90f;
        return wrapDeg((float) Math.toDegrees(Math.atan2(f.z, f.x)));
    }

    public static List<FcrSaContact> queueContacts(ServerLevel sl, BlockPos radarPos,
                                                   List<Long> queue, Set<Long> radarSources,
                                                   long lockedId, long ownShipId) {
        List<FcrSaContact> out = new ArrayList<>();
        if (sl == null || queue == null || queue.isEmpty()) return out;
        Vec3 origin = radarOrigin(sl, radarPos);
        int n = 0;
        for (Long idObj : queue) {
            if (idObj == null || n >= MAX_QUEUE) break;
            long id = idObj;
            Vec3 pos = null;
            Vec3 vel = Vec3.ZERO;
            var ship = VsShipCache.get(sl, id);
            if (ship.isPresent()) {
                pos = ship.get().pos();
                vel = ship.get().vel();
            } else {
                var virt = VirtualTargetRegistry.get(sl, id);
                if (virt.isPresent()) {
                    pos = virt.get().worldPos();
                } else {
                    var ghost = GhostAircraftRegistry.get(sl, id);
                    if (ghost.isPresent()) {
                        pos = ghost.get().pos();
                        vel = ghost.get().vel();
                    }
                }
            }
            if (pos == null) continue;
            byte flags = 0;
            if (radarSources != null && radarSources.contains(id)) flags |= FcrSaContact.SOURCE;
            if (id == lockedId) flags |= FcrSaContact.LOCKED;
            if (ownShipId != 0 && IffRegistry.isFriend(sl, ownShipId, id)) flags |= FcrSaContact.FRIEND;
            out.add(new FcrSaContact(id, rel(origin, pos), vel, flags));
            n++;
        }
        return out;
    }

    public static List<FcrSaContact> inboundAtLocked(ServerLevel sl, BlockPos radarPos,
                                                     long lockedId, Vec3 lockedWorld,
                                                     Set<Integer> ownMunitionIds) {
        List<FcrSaContact> out = new ArrayList<>();
        if (sl == null || lockedId == 0 || lockedWorld == null) return out;
        Vec3 origin = radarOrigin(sl, radarPos);
        Set<Integer> skip = ownMunitionIds != null ? ownMunitionIds : Set.of();
        for (var entry : ActiveMissileIndex.query(sl, lockedWorld, 800.0)) {
            if (out.size() >= MAX_INBOUND) break;
            Entity m = com.yourname.radaraddon.ActiveMissileIndex.resolve(sl, entry.id());
            if (m == null || !m.isAlive()) continue;
            if (skip.contains(m.getId())) continue;
            long tid = m.getPersistentData().getLong("target_ship");
            if (tid == 0) tid = m.getPersistentData().getLong("ai_target_ship");
            if (tid != lockedId) continue;
            Vec3 vel = m.getDeltaMovement().scale(20.0);
            out.add(new FcrSaContact(m.getId(), rel(origin, m.position()), vel, FcrSaContact.INBOUND));
        }
        return out;
    }

    public static Set<Integer> copyIds(Set<Integer> src) {
        return src == null || src.isEmpty() ? Set.of() : new HashSet<>(src);
    }

    public static float wrapDeg(float d) {
        float x = d % 360f;
        if (x < 0) x += 360f;
        return x;
    }
}
