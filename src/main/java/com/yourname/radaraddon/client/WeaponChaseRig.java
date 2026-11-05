package com.yourname.radaraddon.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.function.BinaryOperator;

/**
 * Weapon chase camera shared by the weapon camera (B), the live observer's weapon view and the replay viewer (user 10-22
 * feel, War Thunder / World of Warships style): a chased point that moves with the round and eases onto each new sample,
 * a low-passed chase direction (no snap to velocity), mouse look-around that swings back astern after 1 s hands-off,
 * scroll distance, terrain clip and the blast linger. Per-frame arithmetic only: the caller picks the round's position,
 * velocity and size and owns the world query behind {@code clip}; nothing here reads a level or keeps game objects.
 */
public final class WeaponChaseRig {
    public static final double FOLLOW_BACK = 11.0;
    private float orbitYaw, orbitPitch, distance = 1f;
    private long orbitInputNs;
    private Vec3 chaseDir = new Vec3(0, 0, 1);
    @javax.annotation.Nullable private Vec3 point, target, camera, look;
    /** WCAM-2: the next samples come from another source of the same round; ease across the gap instead of jumping. */
    private boolean glide;

    /** Mouse look-around (degrees, already scaled like Entity.turn). */
    public void look(double dYaw, double dPitch, long nowNs) {
        orbitYaw += (float) dYaw;
        orbitPitch = Mth.clamp(orbitPitch + (float) dPitch, -70f, 70f);
        orbitInputNs = nowNs;
    }

    /** Scroll sets the chase distance (0.5–3× the default), not the zoom. */
    public void zoom(double scrollDelta) {
        distance = Mth.clamp((float) (distance * Math.exp(-scrollDelta * 0.15)), 0.5f, 3f);
    }

    public void resetView() {
        orbitYaw = orbitPitch = 0f;
        distance = 1f;
    }

    /** Forget the round and the camera; the chase direction is kept so a new round starts from the last heading. */
    public void clearTrack() {
        camera = target = point = null;
        glide = false;
    }

    /**
     * The caller switched between the client copy and the server pose of the same round (WCAM-2): ease the chased point
     * across the gap (up to 200 blocks) instead of snapping when it is over 20 blocks. A new round still snaps.
     */
    public void glideOnce() {
        glide = true;
    }

    /** Last chased point (null before the first sample). */
    @javax.annotation.Nullable public Vec3 target() { return target; }
    @javax.annotation.Nullable public Vec3 camera() { return camera; }
    @javax.annotation.Nullable public Vec3 lookAt() { return look; }
    public Vec3 chaseDirection() { return chaseDir; }

    /**
     * One frame of the chase.
     *
     * @param p        measured round position, or null when no source is fresh (the camera then holds on the last point)
     * @param v        direction of travel for the chase direction (any length; ignored when p is null)
     * @param velocity round velocity in blocks per second, used to carry the chased point between samples
     * @param size     largest round dimension in blocks
     * @param clip     returns where the ray from the round to the wanted camera position first hits terrain, or null for a
     *                 clear line; null skips the terrain clip
     * @return false when there is nothing to chase yet (no camera pose this frame)
     */
    public boolean follow(long nowNs, double dt, @javax.annotation.Nullable Vec3 p, Vec3 v, Vec3 velocity, double size,
                          @javax.annotation.Nullable BinaryOperator<Vec3> clip) {
        // The point the camera chases moves with the round's velocity and eases onto the measured position, so the 3-6 block
        // client/server disagreement and pose arrival jitter glide instead of jumping. A stalled source holds it still.
        if (p != null) {
            double gap2 = point == null ? 0.0 : point.distanceToSqr(p);
            if (glide && (point == null || gap2 <= 400.0 || gap2 > 40000.0)) glide = false;
            if (point == null || (gap2 > 400.0 && !glide)) point = p;
            else { Vec3 ahead = point.add(velocity.scale(dt)); point = ahead.add(p.subtract(ahead).scale(1.0 - Math.exp(-dt / 0.1))); }
            p = point;
        }
        if (p == null) {
            if (target == null) return false;
            p = target;
            v = chaseDir;
        }
        target = p;
        if (v.lengthSqr() > 1.0e-8) {
            Vec3 dir = v.normalize();
            chaseDir = chaseDir.add(dir.subtract(chaseDir).scale(1.0 - Math.exp(-dt / 0.18)));
            chaseDir = chaseDir.lengthSqr() < 1.0e-6 ? dir : chaseDir.normalize();
        }
        if (nowNs - orbitInputNs > 1_000_000_000L) {   // hands off: swing back behind the round
            float k = (float) Math.exp(-dt / 0.6);
            orbitYaw *= k;
            orbitPitch *= k;
        }
        float baseYaw = (float) (Mth.atan2(-chaseDir.x, chaseDir.z) * Mth.RAD_TO_DEG);
        float basePitch = (float) (Mth.atan2(-chaseDir.y, Math.sqrt(chaseDir.x * chaseDir.x + chaseDir.z * chaseDir.z)) * Mth.RAD_TO_DEG);
        Vec3 view = Vec3.directionFromRotation(Mth.clamp(basePitch + orbitPitch, -80f, 80f), baseYaw + orbitYaw);
        double dist = Math.max(FOLLOW_BACK, size * 6.0) * distance;
        Vec3 want = p.subtract(view.scale(dist)).add(0, dist * 0.14, 0);
        if (clip != null) {   // never through terrain
            Vec3 hit = clip.apply(p, want);
            if (hit != null) {
                Vec3 back = p.subtract(hit);
                want = back.lengthSqr() > 1.0e-6 ? hit.add(back.normalize().scale(0.4)) : p;
            }
        }
        camera = camera == null ? want : camera.add(want.subtract(camera).scale(1.0 - Math.exp(-dt / 0.05)));
        look = p.add(chaseDir.scale(4.0));
        return true;
    }

    /** The round is gone: hold where we are, keep the blast centred and ease back a little. Returns the camera position. */
    public Vec3 linger(double dt, Vec3 blast, Vec3 fallbackCamera) {
        Vec3 cam = camera != null ? camera : fallbackCamera, away = cam.subtract(blast);
        if (away.lengthSqr() > 1.0e-4) cam = cam.add(away.normalize().scale(6.0 * dt));
        camera = cam;
        look = blast;
        return cam;
    }
}
