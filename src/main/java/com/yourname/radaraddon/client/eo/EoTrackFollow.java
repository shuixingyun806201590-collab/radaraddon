package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.eo.OpticalTargetKind;
import com.yourname.radaraddon.eo.OpticalTargetRef;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Where the pod camera and the track gate point between 10 Hz observations. Display only; the server's
 * observation stays authoritative for lock, launch and weapons.
 * <p>
 * Only a fresh TRACKING state may use the client's own interpolated copy of the tracked entity or ship.
 * ACQUIRING and MEMORY ease toward the server's aim point, so an obscured target's live position is never shown.
 */
public final class EoTrackFollow {
    private static Vec3 smoothed;
    private static long lastNanos;
    private static UUID cachedUuid;
    private static int cachedId = -1;
    private static int rescanCooldown;

    private EoTrackFollow() {}

    public static void reset() {
        smoothed = null;
        lastNanos = 0L;
        cachedUuid = null;
        cachedId = -1;
        rescanCooldown = 0;
    }

    /** Null when there is nothing to follow. */
    public static Vec3 point(Minecraft mc, EoStatePacket state, boolean fresh, float partial) {
        return flightPoint(mc, state, fresh, partial, Integer.MIN_VALUE, false);
    }

    /** The wing camera already picked an entity id. Never rescan an entire entity list per frame. */
    static Vec3 flightPoint(Minecraft mc, EoStatePacket state, boolean fresh, float partial, int entityNumber, boolean centre) {
        if (mc.level == null || state == null || state.aim == null || state.target == null) {
            reset();
            return null;
        }
        long now = System.nanoTime();
        double seconds = lastNanos == 0L ? 0.0 : Math.min(0.25, (now - lastNanos) * 1.0e-9);
        lastNanos = now;
        Vec3 live = fresh && "TRACKING".equals(state.trackState) ? live(mc, state.target, partial, entityNumber, centre) : null;
        if (live != null) {
            smoothed = live;
            return live;
        }
        Vec3 aim = state.aim;
        // A far jump (new target, re-acquire) snaps instead of sweeping the camera across the map.
        if (smoothed == null || smoothed.distanceToSqr(aim) > 64.0 * 64.0) {
            smoothed = aim;
        } else {
            double t = EoCameraMath.TRACK_SMOOTH_SECONDS;
            smoothed = new Vec3(EoCameraMath.approach(smoothed.x, aim.x, seconds, t),
                    EoCameraMath.approach(smoothed.y, aim.y, seconds, t),
                    EoCameraMath.approach(smoothed.z, aim.z, seconds, t));
        }
        return smoothed;
    }

    /** Rough radius in blocks for sizing the track gate; 2 for a point or anything unresolved. */
    public static double radius(Minecraft mc, EoStatePacket state) {
        if (mc.level == null || state == null || state.target == null) return 2.0;
        OpticalTargetRef t = state.target;
        if (t.kind() == OpticalTargetKind.ENTITY) {
            Entity e = entity(mc, t.entityId());
            if (e != null) return Math.max(0.5, Math.max(e.getBbWidth(), e.getBbHeight()) * 0.5);
        }
        if (t.kind() == OpticalTargetKind.SHIP) {
            var box = VsPhysics.worldBounds(VsPhysics.shipById(mc.level, t.shipId()));
            if (box != null) return Math.max(1.0, Math.min(40.0, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) * 0.5));
        }
        return 2.0;
    }

    private static Vec3 live(Minecraft mc, OpticalTargetRef target, float partial, int entityNumber, boolean centre) {
        if (!mc.level.dimension().location().equals(target.dimension())) return null;
        if (target.kind() == OpticalTargetKind.WORLD_POINT) return target.point();
        if (target.kind() == OpticalTargetKind.SHIP) {
            Object ship = VsPhysics.shipById(mc.level, target.shipId());
            if (ship == null) return null;
            var local = centre ? VsPhysics.localBounds(ship) : null;
            return VsPhysics.pointToWorld(ship, local != null ? local.getCenter() : target.point(), true);
        }
        if (target.kind() == OpticalTargetKind.ENTITY) {
            Entity e = entityNumber == Integer.MIN_VALUE ? entity(mc, target.entityId()) : mc.level.getEntity(entityNumber);
            if (e == null || !e.isAlive() || !target.entityId().equals(e.getUUID())) return null;
            Vec3 offset = centre ? e.getBoundingBox().getCenter().subtract(e.position()) : target.point();
            return e.getPosition(partial).add(offset);
        }
        return null; // Logical munitions have no client entity to interpolate.
    }

    private static Entity entity(Minecraft mc, UUID id) {
        if (id == null) return null;
        if (id.equals(cachedUuid) && cachedId >= 0) {
            Entity e = mc.level.getEntity(cachedId);
            if (e != null && e.isAlive() && id.equals(e.getUUID())) return e;
        }
        if (id.equals(cachedUuid) && rescanCooldown-- > 0) return null;
        cachedUuid = id;
        cachedId = -1;
        rescanCooldown = 10;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (id.equals(e.getUUID()) && e.isAlive()) {
                cachedId = e.getId();
                return e;
            }
        }
        return null;
    }
}
