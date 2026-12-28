package com.yourname.radaraddon.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.function.BinaryOperator;

/**
 * Weapon chase camera shared by the weapon camera (B), the live observer's weapon view and the replay viewer.
 * WCAM-3 (user 11-05: "反正不够平滑，做成战争雷霆 / 战舰世界的跟随视角"): War Thunder / World of Warships style.
 * <ul>
 *   <li>The tracked point is the measured round itself (what is drawn stays on the crosshair, even in a hard turn); a
 *       noisy source (server poses) can ask for light smoothing, and a source switch of the same round leaves an offset
 *       that fades over 0.25 s instead of a jump.</li>
 *   <li>The camera is rigid on that tracked point: no positional lag, so the round sits at the same spot on screen at any
 *       speed (the old 0.05 s camera smoothing trailed a 500 m/s round by 25 blocks, and the gap breathed with speed).</li>
 *   <li>Only the chase heading is lazy (critically damped, 0.35 s): in a turn the camera swings round behind the round
 *       and the round drifts a little across the screen, the WT/WoWS feel.</li>
 *   <li>Mouse: 1:1 orbit round the round, swings back astern 1 s after hands-off (eased, not snapped); scroll distance
 *       eases; terrain pulls the camera in at once and lets it out slowly.</li>
 * </ul>
 * Per-frame arithmetic only: the caller picks the round's position, velocity and size and owns the world query behind
 * {@code clip}; nothing here reads a level or keeps game objects.
 */
public final class WeaponChaseRig {
    public static final double FOLLOW_BACK = 11.0;
    /** Filter time constants (s): position correction, velocity low-pass, heading, distance, clip release, orbit return. */
    static final double TAU_VEL = 0.05, TAU_BLEND = 0.25, TAU_DIR = 0.35, TAU_DIST = 0.2, TAU_CLIP_OUT = 0.5, TAU_ORBIT = 0.35;
    /** Height of the camera above the chase line, as a share of the distance (round sits just under the screen centre). */
    static final double LIFT = 0.14;
    private float orbitYaw, orbitPitch, distance = 1f;
    private long orbitInputNs;
    private Vec3 chaseDir = new Vec3(0, 0, 1);
    @javax.annotation.Nullable private Vec3 point, vel, target, camera, look;
    /** Source-switch offset (fades), and the caller's smoothing for a noisy source (s, 0 = exact). */
    private Vec3 offset = Vec3.ZERO;
    private double smoothing;
    private double dist = -1, clipDist = -1;
    /** WCAM-2: the next samples come from another source of the same round; ease across the gap instead of jumping. */
    private boolean glide;

    /** Mouse look-around (degrees, already scaled like Entity.turn): 1:1, no smoothing on the input. */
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
        camera = target = point = vel = look = null;
        offset = Vec3.ZERO;
        dist = clipDist = -1;
        glide = false;
    }

    /**
     * The caller switched between the client copy and the server pose of the same round (WCAM-2): the gap (up to 200
     * blocks) becomes an offset that fades over 0.25 s instead of a jump. A new round: call clearTrack.
     */
    public void glideOnce() {
        glide = true;
    }

    /** Smoothing time constant for this source (seconds; 0 = track the measurement exactly, as for a drawn entity). */
    public void smoothing(double tauSeconds) {
        smoothing = Math.max(0.0, tauSeconds);
    }

    /** Low-passed round velocity (blocks/s), null before the first sample. */
    @javax.annotation.Nullable public Vec3 velocity() { return vel; }

    /** Last chased point (null before the first sample). */
    @javax.annotation.Nullable public Vec3 target() { return target; }
    @javax.annotation.Nullable public Vec3 camera() { return camera; }
    @javax.annotation.Nullable public Vec3 lookAt() { return look; }
    public Vec3 chaseDirection() { return chaseDir; }

    static double k(double dt, double tau) {
        return dt <= 0 ? 0.0 : 1.0 - Math.exp(-dt / tau);
    }

    /**
     * One frame of the chase.
     *
     * @param p        measured round position, or null when no source is fresh (the tracked point coasts 0.25 s, then holds)
     * @param v        direction of travel (any length), used when the velocity is too small to give a heading
     * @param velocity round velocity in blocks per second
     * @param size     largest round dimension in blocks
     * @param clip     returns where the ray from the round to the wanted camera position first hits terrain, or null for a
     *                 clear line; null skips the terrain clip
     * @return false when there is nothing to chase yet (no camera pose this frame)
     */
    public boolean follow(long nowNs, double dt, @javax.annotation.Nullable Vec3 p, Vec3 v, Vec3 velocity, double size,
                          @javax.annotation.Nullable BinaryOperator<Vec3> clip) {
        if (p == null && point == null) return false;
        if (p != null) {
            Vec3 ahead = point == null ? p : point.add(vel.scale(dt));
            double gap2 = ahead.distanceToSqr(p.add(offset));
            if (point == null || gap2 > 40000.0) {   // first sample or a teleport: snap (callers clearTrack on a new round)
                point = p;
                vel = velocity;
                offset = Vec3.ZERO;
            } else {
                if (glide) offset = ahead.subtract(p);   // switch: keep the view where it is, fade the difference out
                offset = offset.scale(1.0 - k(dt, TAU_BLEND));
                vel = vel.add(velocity.subtract(vel).scale(k(dt, TAU_VEL)));
                Vec3 want = p.add(offset);
                point = smoothing <= 0 ? want : ahead.add(want.subtract(ahead).scale(k(dt, smoothing)));
            }
            glide = false;
            coastNs = nowNs;
        } else if (vel != null && nowNs - coastNs < 250_000_000L) {   // no fresh source: coast briefly, then hold
            point = point.add(vel.scale(dt));
        }
        target = point;
        Vec3 heading = vel != null && vel.lengthSqr() > 1.0 ? vel : (p != null ? v : Vec3.ZERO);
        if (heading.lengthSqr() > 1.0e-8) {
            Vec3 dir = heading.normalize();
            if (camera == null) chaseDir = dir;
            else {
                chaseDir = chaseDir.add(dir.subtract(chaseDir).scale(k(dt, TAU_DIR)));
                chaseDir = chaseDir.lengthSqr() < 1.0e-6 ? dir : chaseDir.normalize();
            }
        }
        if (nowNs - orbitInputNs > 1_000_000_000L) {   // hands off: swing back behind the round
            float q = (float) Math.exp(-(dt <= 0 ? 0 : dt) / TAU_ORBIT);
            orbitYaw *= q;
            orbitPitch *= q;
        }
        float baseYaw = (float) (Math.atan2(-chaseDir.x, chaseDir.z) * Mth.RAD_TO_DEG);
        float basePitch = (float) (Math.atan2(-chaseDir.y, Math.sqrt(chaseDir.x * chaseDir.x + chaseDir.z * chaseDir.z)) * Mth.RAD_TO_DEG);
        float pitch = Mth.clamp(basePitch + orbitPitch, -80f, 80f), yaw = baseYaw + orbitYaw;
        Vec3 view = Vec3.directionFromRotation(pitch, yaw);
        Vec3 up = Vec3.directionFromRotation(pitch - 90f, yaw);
        Vec3 back = up.scale(LIFT).subtract(view);
        double want = Math.max(FOLLOW_BACK, size * 6.0) * distance;
        dist = dist < 0 ? want : dist + (want - dist) * k(dt, TAU_DIST);
        double d = dist;
        if (clip != null) {   // never through terrain: pull in at once, let out slowly
            Vec3 full = point.add(back.scale(d));
            Vec3 hit = clip.apply(point, full);
            double free = d;
            if (hit != null) free *= clearFraction(point, full, hit);
            clipDist = clipDist < 0 || free < clipDist ? free : clipDist + (free - clipDist) * k(dt, TAU_CLIP_OUT);
            d = Math.min(d, clipDist);
        } else {
            clipDist = -1;
        }
        camera = point.add(back.scale(d));
        look = point.add(view.scale(4.0));
        return true;
    }

    private long coastNs;

    // Clearance is measured along the actual ray, including the lift and any pitch. Never force a
    // minimum camera distance through a wall when the round itself is less than 0.4 blocks away.
    private static double clearFraction(Vec3 origin, Vec3 full, Vec3 hit) {
        double length = origin.distanceTo(full);
        return length < 1.0e-6 ? 0.0 : Mth.clamp((origin.distanceTo(hit) - 0.4) / length, 0.0, 1.0);
    }

    public Vec3 linger(double dt, Vec3 blast, Vec3 fallbackCamera) {
        return linger(dt, blast, fallbackCamera, null);
    }

    /** The round is gone: hold where we are, keep the blast centred and ease back a little. */
    public Vec3 linger(double dt, Vec3 blast, Vec3 fallbackCamera, @javax.annotation.Nullable BinaryOperator<Vec3> clip) {
        Vec3 cam = camera != null ? camera : fallbackCamera, away = cam.subtract(blast);
        if (away.lengthSqr() > 1.0e-4) cam = cam.add(away.normalize().scale(6.0 * dt));
        if (clip != null) {
            Vec3 hit = clip.apply(blast, cam);
            if (hit != null) cam = blast.add(cam.subtract(blast).scale(clearFraction(blast, cam, hit)));
        }
        camera = cam;
        look = blast;
        return cam;
    }
}
