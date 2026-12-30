package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.client.worldmap.WorldMapSaClient;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Client camera cue only. Never supplies a fire-control reference. */
public final class CannonSoftTrack {
    private static final long DWELL = 1_000_000_000L, GRACE = 150_000_000L;
    private static final double RANGE = 2000;
    private static long own, candidate, seen, dwell;
    private static boolean locked, missing, manual, pulling;
    private static double biasYaw, biasPitch;
    private static Vec3 point;
    private CannonSoftTrack() {}

    public static void clear() {
        candidate = own = seen = dwell = 0;
        locked = missing = manual = pulling = false;
        biasYaw = biasPitch = 0;
        point = null;
    }

    public static boolean isLocked() { return locked; }
    static Vec3 displayPoint() { return point; }
    static double progress() { return Math.min(1, (double)dwell / DWELL); }
    static String code() { return locked ? "TRK" : point != null ? "ACQ" : null; }

    static void sample(long id, Vec3 center, long now) {
        if (id == 0) {
            if (now - seen > GRACE) clear();
            else missing = true;
            return;
        }
        if (candidate != id || now - seen > GRACE) {
            candidate = id;
            dwell = 0;
        } else if (!missing) dwell += Math.max(0, Math.min(now - seen, GRACE));
        missing = false;
        seen = now;
        point = center;
        if (dwell >= DWELL) {
            locked = true;
            pulling = true;
        }
    }

    private static boolean enabled(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.player.isAlive() && mc.screen == null
                && mc.isWindowActive() && FlightPhotoView.cinematic() && FlightPhotoView.selected()
                && FlightPhotoView.blend() >= .7 && FlightPhotoWeapons.cannonDirect();
    }

    private static boolean valid(Vec3 eye, Vec3 at) {
        double d = at == null ? 0 : eye.distanceToSqr(at);
        return d >= 64 && d <= RANGE * RANGE;
    }

    static double angle(double zoom) {
        return Math.toRadians(Math.max(2, 5 / Math.sqrt(Math.max(1, zoom))));
    }

    static void tick(Minecraft mc) {
        Vec3 eye = CraftClient.photoPosition();
        if (!enabled(mc) || eye == null) { clear(); return; }
        Object seat = VsPhysics.seatedShip(mc.player);
        long id = VsPhysics.shipId(seat);
        if (id != own) clear();
        if (id <= 0) return;
        own = id;
        if (locked) { follow(eye); return; }
        if (candidate != 0 && (WorldMapSaClient.isFriend(candidate)
                || VsPhysics.loadedShipById(mc.level, candidate) == null)) { clear(); own = id; }
        Vec3 axis = Vec3.directionFromRotation(CraftClient.photoPitch(), CraftClient.photoYaw()).normalize();
        Vec3 end = eye.add(axis.scale(RANGE));
        var ray = WorldShipRayClip.clip(mc.level, eye, end, id);
        long direct = ray != null && valid(eye, ray.location()) ? ray.shipId() : 0;
        AABB frame = VsPhysics.worldBounds(seat);
        double cone = angle(FlightPhotoView.zoom());
        double min = Math.cos(cone);
        Vec3 best = null;
        long bestId = 0;
        var ships = VsPhysics.rayShips(mc.level, eye, end, RANGE * Math.sin(cone));
        for (int i = -1; i < ships.size(); i++) {
            if (i == -1 && direct <= 0) continue;
            Object ship = i == -1 ? VsPhysics.loadedShipById(mc.level, direct) : ships.get(i);
            long key = VsPhysics.shipId(ship);
            if (key <= 0 || key == id || i >= 0 && key == direct) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null || frame != null && frame.intersects(box)) continue;
            Vec3 center = box.getCenter();
            if (!valid(eye, center)) continue;
            double score = key == direct ? 1 : center.subtract(eye).normalize().dot(axis);
            if (score < min || WorldMapSaClient.isFriend(key) || VsPhysics.loadedShipById(mc.level, key) == null) continue;
            if (key != direct) {
                var line = WorldShipRayClip.clip(mc.level, eye, center, id);
                if (line == null || !line.miss() && line.shipId() != key
                        && eye.distanceToSqr(line.location()) < box.distanceToSqr(eye)) continue;
            }
            best = center;
            bestId = key;
            min = score;
            if (key == direct) break;
        }
        sample(bestId, best, System.nanoTime());
    }

    public static Vec3 follow(Vec3 eye) {
        if (!locked) return null;
        var mc = Minecraft.getInstance();
        if (!enabled(mc) || WorldMapSaClient.isFriend(candidate)) { clear(); return null; }
        Object ship = VsPhysics.loadedShipById(mc.level, candidate);
        var box = VsPhysics.worldBounds(ship);
        if (box == null || !valid(eye, box.getCenter())) { clear(); return null; }
        Vec3 center = box.getCenter();
        var local = VsPhysics.pointToLocal(ship, center, false);
        var render = local == null ? null : VsPhysics.pointToWorld(ship, local, true);
        point = render != null && render.distanceToSqr(center) < 4096 ? render : center;
        return point;
    }

    public static void offset(double dy, double dp, double dt) {
        if (pulling) {
            biasYaw = Math.IEEEremainder(dy, 360);
            biasPitch = dp;
            pulling = false;
        }
        if (!manual) {
            double k = Math.exp(-Math.max(0, dt) / .055);
            biasYaw *= k;
            biasPitch *= k;
        }
    }

    public static double yaw() { return biasYaw; }
    public static double pitch() { return biasPitch; }

    public static void nudge(double dx, double dy, double zoom, double roll) {
        if (!locked || !Double.isFinite(dx + dy) || dx == 0 && dy == 0) return;
        double r = Math.toRadians(roll), c = Math.cos(r) / zoom, s = Math.sin(r) / zoom;
        manual = true;
        pulling = false;
        biasYaw = Math.max(-18, Math.min(18, biasYaw + dx*c - dy*s));
        biasPitch = Math.max(-15, Math.min(15, biasPitch + dy*c + dx*s));
    }
}
