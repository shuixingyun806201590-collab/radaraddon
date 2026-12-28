package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.client.worldmap.WorldMapSaClient;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.eo.OpticalTargetKind;
import com.yourname.radaraddon.eo.OpticalTargetRef;
import com.yourname.radaraddon.eo.OpticalTuning;
import com.yourname.radaraddon.radar.EoHeadAimRules;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanContactRegistry;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A sight hint, never a client lock. The server measures the actual surface from its own gimbal.
 * A direct hit on a large or hollow hull may need a local surface anchor instead of the box centre.
 */
public record FlightPhotoPick(long shipId, UUID entityId, int entityNumber, Vec3 point, Vec3 localAnchor, int shipIndex) {
    private static final int MAX_ENTITIES = 512, MAX_HULLS = 128;
    private static final double RANGE = OpticalTuning.ACQUIRE_RANGE;
    /** Bounded photo-tick shortlist. Null outside the image view. No GUI or world references. */
    static FlightPhotoPick[] imageHints;

    public FlightPhotoPick(long shipId, UUID entityId, int entityNumber, Vec3 point) {
        this(shipId, entityId, entityNumber, point, null, -1);
    }

    public FlightPhotoPick(long shipId, UUID entityId, int entityNumber, Vec3 point, Vec3 localAnchor) {
        this(shipId, entityId, entityNumber, point, localAnchor, -1);
    }

    public boolean area() { return shipId == 0 && entityId == null; }

    public boolean same(FlightPhotoPick other) {
        if (other == null) return false;
        if (shipId > 0) return shipId == other.shipId;
        if (entityId != null) return entityId.equals(other.entityId);
        return other.area() && near(other.point);
    }

    /** TRACK's search rings can return a different body. A different UUID or a nearby ship is not this pick. */
    public boolean matches(OpticalTargetRef target) {
        if (target == null) return false;
        return switch (target.kind()) {
            case SHIP -> shipId > 0 && shipId == target.shipId();
            case ENTITY -> entityId != null && entityId.equals(target.entityId());
            case WORLD_POINT -> area() && near(target.point());
            case MUNITION -> false;
        };
    }

    private boolean near(Vec3 p) {
        return point.distanceToSqr(p) <= OpticalTuning.SAME_SPOT_TOLERANCE_SQ;
    }

    /** A streamed list can change order. Recheck the exact id at this slot instead of scanning the whole list. */
    private Object ship(Minecraft mc) {
        Object loaded = VsPhysics.loadedShipById(mc.level, shipId);
        if (loaded != null || shipIndex < 0) return loaded;
        var ships = VsPhysics.allShips(mc.level);
        if (shipIndex >= ships.size()) return null;
        Object known = ships.get(shipIndex);
        return VsPhysics.shipId(known) == shipId && VsPhysics.isShipInDimension(mc.level, known) ? known : null;
    }

    /** The server sees a surface hit. The intended body can be much larger than a point tolerance. */
    boolean covers(Minecraft mc, Vec3 hit) {
        if (!OpticalTargetRef.finite(hit)) return false;
        if (area()) return near(hit);
        AABB bounds;
        if (shipId > 0) {
            Object ship = ship(mc);
            bounds = ship == null ? null : VsPhysics.worldBounds(ship);
        } else {
            Entity e = mc.level.getEntity(entityNumber);
            bounds = e != null && entityId.equals(e.getUUID()) && e.isAlive() ? e.getBoundingBox() : null;
        }
        return bounds != null && bounds.inflate(OpticalTuning.SAME_SPOT_TOLERANCE).contains(hit);
    }

    /** Check known exclusions on server observations too. A distant target can be outside client streaming. */
    public static boolean rejected(Minecraft mc, long own, OpticalTargetRef target) {
        if (!live(mc) || target == null || !mc.level.dimension().location().equals(target.dimension())) return true;
        if (target.kind() == OpticalTargetKind.SHIP) {
            return target.shipId() == own || WorldMapSaClient.isFriend(target.shipId());
        }
        if (target.kind() == OpticalTargetKind.ENTITY) {
            int left = MAX_ENTITIES;
            for (Entity e : mc.level.entitiesForRendering()) {
                if (--left < 0) break;
                if (e.getUUID().equals(target.entityId())) return excluded(mc, e);
            }
        }
        return false;
    }

    public static FlightPhotoPick pick(Minecraft mc, Vec3 eye, Vec3 look, long own, double zoom) {
        if (!live(mc) || !OpticalTargetRef.finite(eye) || !OpticalTargetRef.finite(look)
                || !Double.isFinite(zoom) || look.lengthSqr() < 1e-8) return null;
        Vec3 axis = look.normalize(), end = eye.add(axis.scale(RANGE));
        WorldShipRayHit ray = WorldShipRayClip.clip(mc.level, eye, end, own);
        if (ray == null || !OpticalTargetRef.finite(ray.location())) return null;
        AABB frame = ownBox(mc, own);
        FlightPhotoPickCone cone = new FlightPhotoPickCone(eye, axis, zoom);
        if (imageHints != null) {
            for (FlightPhotoPick p : imageHints) {
                if (p != null) cone.offer(p, cone.score(p.point(), true));
            }
        }
        Entity direct = null;
        Vec3 stop = ray.location();
        int left = MAX_ENTITIES;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (--left < 0) break;
            if (!e.isAlive() || !e.isPickable()) continue;
            AABB box = e.getBoundingBox();
            if (box.contains(eye) || frame != null && frame.intersects(box)) continue;
            Vec3 p = box.getCenter();
            double score = cone.score(p);
            Vec3 entry = box.intersects(eye, stop) ? box.clip(eye, stop).orElse(null) : null;
            // VS collider and rider tests can be expensive. Only inspect bodies relevant to this ray.
            if ((entry == null && score >= cone.limit()) || !body(mc, e)) continue;
            if (score < cone.limit()) cone.offer(new FlightPhotoPick(0, e.getUUID(), e.getId(), p), score);
            if (entry != null) { stop = entry; direct = e; }
        }
        // A friend on the cross masks everything behind it, including AREA on the ground.
        if (direct != null) return new FlightPhotoPick(0, direct.getUUID(), direct.getId(),
                direct.getBoundingBox().getCenter()).visible(mc, eye, own, frame);
        if (ray.shipId() > 0) {
            long id = ray.shipId();
            Object ship = VsPhysics.loadedShipById(mc.level, id);
            AABB box = VsPhysics.worldBounds(ship);
            if (blockedHull(id, own, box, frame)) return null;
            Vec3 centre = box.getCenter();
            if (Double.isFinite(cone.score(centre))) {
                FlightPhotoPick centred = new FlightPhotoPick(id, null, -1, centre).visible(mc, eye, own, frame);
                if (centred != null) return centred;
            }
            Vec3 anchor = VsPhysics.pointToLocal(ship, ray.location(), true);
            return OpticalTargetRef.finite(anchor) && inRange(eye, ray.location())
                    ? new FlightPhotoPick(id, null, -1, ray.location(), anchor) : null;
        }

        // The shared VS grid pads the ray by 64 blocks. Do not enumerate the saved ship index.
        var ships = VsPhysics.rayShips(mc.level, eye, end);
        for (int i = 0, n = Math.min(ships.size(), MAX_HULLS); i < n; i++) {
            Object ship = ships.get(i);
            long id = VsPhysics.shipId(ship);
            if (id <= 0 || id == own) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null || frame != null && frame.intersects(box)) continue;
            Vec3 p = box.getCenter();
            double score = cone.score(p);
            if (score < cone.limit()) cone.offer(new FlightPhotoPick(id, null, -1, p), score);
        }
        for (FlightPhotoPick hint : cone.best) {
            if (hint == null) break;
            FlightPhotoPick visible = hint.visible(mc, eye, own, frame);
            if (visible != null) return visible;
        }
        Vec3 far = com.yourname.radaraddon.guidance.FarOptics.pick(mc.level, eye, stop);
        if (far != null && inRange(eye, far)) return new FlightPhotoPick(0, null, -1, far);
        return !ray.miss() && inRange(eye, ray.location()) ? new FlightPhotoPick(0, null, -1, ray.location()) : null;
    }

    /** Pending acquisition only. MEMORY must use the server estimate, never the live ship/entity. */
    public FlightPhotoPick sample(Minecraft mc, Vec3 eye, long own) {
        if (!live(mc) || !OpticalTargetRef.finite(eye)) return null;
        return visible(mc, eye, own, ownBox(mc, own));
    }

    FlightPhotoPick visible(Minecraft mc, Vec3 eye, long own, AABB frame) {
        Vec3 p = point;
        Entity target = null;
        Object hull = null;
        if (shipId > 0) {
            hull = ship(mc);
            AABB box = VsPhysics.worldBounds(hull);
            if (blockedHull(shipId, own, box, frame)) return null;
            p = localAnchor == null ? box.getCenter() : VsPhysics.pointToWorld(hull, localAnchor, true);
        } else if (entityId != null) {
            target = mc.level.getEntity(entityNumber);
            if (target == null || !entityId.equals(target.getUUID()) || !body(mc, target)
                    || excluded(mc, target) || frame != null && frame.intersects(target.getBoundingBox())) return null;
            p = target.getBoundingBox().getCenter();
        }
        if (!inRange(eye, p)) return null;
        // AABB.clip excludes the endpoint. Cross the original surface slightly to verify the actual voxel.
        Vec3 end = target != null ? target.getBoundingBox().clip(eye, p).orElse(p)
                : p.add(p.subtract(eye).normalize().scale(.1));
        WorldShipRayHit hit = WorldShipRayClip.clip(mc.level, eye, end, own);
        if (hit == null) return null;
        if (hit.miss()) {
            if (target == null) {
                // VS can stream the transform before the shipyard column. Only the image-view shortlist
                // may cue such a hull; no invented surface, no AREA fallback, and no local lock claim.
                if (hull == null || shipIndex < 0 || localAnchor != null) return null;
                AABB local = VsPhysics.localBounds(hull);
                if (local == null) return null;
                Vec3 c = local.getCenter();
                if (mc.level.getChunkSource().hasChunk((int)Math.floor(c.x) >> 4, (int)Math.floor(c.z) >> 4)) return null;
            }
        } else if (target != null || hit.shipId() != shipId) return null;
        if (area() && hit.location().distanceToSqr(p) > OpticalTuning.SURFACE_HIT_TOLERANCE_SQ) return null;
        Vec3 stop = hit.location();
        int left = MAX_ENTITIES;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (--left < 0) break;
            if (e == target) continue;
            AABB box = e.getBoundingBox();
            if (frame != null && frame.intersects(box) || box.contains(eye)) continue;
            if (box.intersects(eye, stop) && box.clip(eye, stop).isPresent() && body(mc, e)) return null;
        }
        return new FlightPhotoPick(shipId, entityId, entityNumber, p, localAnchor, shipIndex);
    }

    private static boolean live(Minecraft mc) {
        return mc != null && mc.player != null && VsPhysics.isLiveLevel(mc.level);
    }

    static boolean inRange(Vec3 from, Vec3 to) {
        if (!OpticalTargetRef.finite(to)) return false;
        double d = from.distanceToSqr(to);
        return d >= EoHeadAimRules.MIN_RANGE * EoHeadAimRules.MIN_RANGE && d <= RANGE * RANGE;
    }

    static AABB ownBox(Minecraft mc, long own) {
        AABB b = VsPhysics.worldBounds(VsPhysics.shipById(mc.level, own));
        return b == null ? null : b.inflate(2);
    }

    private static boolean blockedHull(long id, long own, AABB box, AABB frame) {
        return box == null || id == own || frame != null && frame.intersects(box) || WorldMapSaClient.isFriend(id);
    }

    static boolean body(Minecraft mc, Entity e) {
        return e != mc.player && e.isAlive() && e.isPickable() && !e.isSpectator()
                && !(e instanceof PeriscopeCameraEntity) && e.getRootVehicle() != mc.player.getRootVehicle()
                && !BreadMissileVsSafety.isVsCollider(e);
    }

    static boolean excluded(Minecraft mc, Entity e) {
        return e == mc.player || e.getRootVehicle() == mc.player.getRootVehicle() || mc.player.isAlliedTo(e)
                || e instanceof LoyalWingmanEntity && WorldMapSaClient.isFriend(WingmanContactRegistry.idOf(e.getUUID()));
    }

}
