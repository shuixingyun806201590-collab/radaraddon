package com.yourname.radaraddon.client.director;

import com.yourname.radaraddon.client.MunitionDisplay;
import com.yourname.radaraddon.client.MunitionSmoothing;
import com.yourname.radaraddon.munition.runtime.MunitionTypes;
import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keep the same logical id across native -> virtual transitions. A despawn is not a hit. */
final class CaptureMunitions {
    private static final int LIMIT = 20;
    private static final EntityTypeTest<Entity, Projectile> TEST = EntityTypeTest.forClass(Projectile.class);
    private final CaptureWriter writer;
    private final List<Projectile> nearby = new ArrayList<>(LIMIT);
    private final Map<UUID, Projectile> entities = new LinkedHashMap<>();
    private final Map<UUID, MunitionSnapshot> snapshots = new LinkedHashMap<>();
    private final Map<UUID, String> ids = new LinkedHashMap<>();
    private final Map<UUID, String> launchers = new LinkedHashMap<>();

    CaptureMunitions(CaptureWriter writer) { this.writer = writer; }

    void update(MunitionSnapshot row, Vec3 center) {
        if (snapshots.size() >= LIMIT && !snapshots.containsKey(row.id())) return;
        if (center.distanceToSqr(row.x(), row.y(), row.z()) <= DirectorScene.VEHICLE_RADIUS_SQ) snapshots.put(row.id(), row);
    }

    void joined(Projectile projectile, Vec3 center) {
        if (entities.size() < LIMIT && projectile.position().distanceToSqr(center) <= DirectorScene.VEHICLE_RADIUS_SQ) {
            entities.put(projectile.getUUID(), projectile);
        }
    }

    void sample(ClientLevel level, Vec3 center, int t, String source, Entity player, List<CaptureActor> actors) {
        if (t % DirectorSenses.STEP == 0) {
            nearby.clear();
            level.getEntities(TEST, new AABB(center, center).inflate(DirectorScene.VEHICLE_RADIUS), Entity::isAlive, nearby, LIMIT);
            for (var e : nearby) joined(e, center);
        }
        int end = actors.size() + LIMIT;
        var virtual = snapshots.values().iterator();
        while (virtual.hasNext()) {
            var row = virtual.next();
            Vec3 p = MunitionDisplay.recordedPosition(row.id());
            if (!nearby(p, center)) {
                virtual.remove();
                continue;
            }
            String type = MunitionTypes.CATALOG.requireKind(row.kind()).id();
            capture(row.id(), type, p, row.vx(), row.vy(), row.vz(), source, player, t, actors);
        }
        var nativeRows = entities.values().iterator();
        while (nativeRows.hasNext()) {
            var e = nativeRows.next();
            if (e.isRemoved() || e.level() != level || !nearby(e.position(), center)) {
                nativeRows.remove();
                continue;
            }
            if (actors.size() == end || snapshots.containsKey(e.getUUID())) continue;
            Vec3 p = MunitionSmoothing.recordedPosition(e);
            if (!nearby(p, center)) continue;
            Vec3 v = e.getDeltaMovement();
            capture(e.getUUID(), DirectorScene.registryId(e), p, v.x*20, v.y*20, v.z*20, source, player, t, actors);
        }
    }

    private static boolean nearby(Vec3 p, Vec3 center) {
        return p != null && p.distanceToSqr(center) <= DirectorScene.VEHICLE_RADIUS_SQ;
    }

    private void capture(UUID uuid, String type, Vec3 p, double vx, double vy, double vz, String source,
                         Entity player, int t, List<CaptureActor> actors) {
        String id = ids.get(uuid);
        if (id != null && !launchers.containsKey(uuid)) return; // Confirmed terminal event.
        boolean fresh = id == null;
        if (fresh) id = "proj_" + uuid;
        var a = new CaptureActor(id, "projectile", type, p.x, p.y, p.z,
                Math.toDegrees(Math.atan2(-vx, vz)), -Math.toDegrees(Math.atan2(vy, Math.hypot(vx, vz))),
                0, vx, vy, vz, null);
        if (!a.valid()) return;
        actors.add(a);
        if (fresh) {
            if (ids.size() >= 512) launchers.remove(evict());
            Projectile projectile = entities.get(uuid);
            Entity owner = projectile == null ? null : projectile.getOwner();
            String launcher = owner == player ? source : owner == null ? "unknown" : DirectorScene.entityId(owner);
            ids.put(uuid, id);
            launchers.put(uuid, launcher);
            writer.event(CaptureEvent.projectile(t, "PROJECTILE_SPAWN", launcher, id, p.x, p.y, p.z));
        }
    }

    private UUID evict() {
        UUID oldest = ids.keySet().iterator().next();
        ids.remove(oldest);
        return oldest;
    }

    void hit(int tick, UUID uuid, double x, double y, double z) {
        if (!Double.isFinite(x + y + z)) return;
        String launcher = launchers.remove(uuid);
        if (launcher == null) return;
        writer.event(CaptureEvent.projectile(tick, "PROJECTILE_HIT", launcher, ids.get(uuid), x, y, z));
        entities.remove(uuid);
        snapshots.remove(uuid);
    }
}
