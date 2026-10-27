package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.WeaponChaseRig;
import com.yourname.radaraddon.client.observer.replay.*;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Replay munition follow: the live weapon camera's chase rig on a recorded track. After the end point it holds for
 * 2 s of replay time, then hands back to the launching vehicle — the vehicle nearest the first sample, if that sample lies
 * within its box (+8 blocks). With no such vehicle it stays on the end point.
 */
public final class ReplayChase {
    public static final long LINGER_MS = 2000;
    public static final double LAUNCH_INFLATE = 8;
    public static final int NONE = 0, FOLLOWING = 1, LINGER = 2, RETURN = 3, HOLD = 4, BEFORE = 5;
    private final WeaponChaseRig rig = new WeaponChaseRig();
    private ReplayMunitionTrack track;
    private long launcher;

    public boolean active() { return track != null; }
    public ReplayMunitionTrack track() { return track; }
    public UUID id() { return track == null ? null : track.id(); }
    public long launcher() { return launcher; }
    public WeaponChaseRig rig() { return rig; }

    public boolean follow(ReplayClip clip, UUID id) {
        ReplayMunitionTrack next = ReplayMunitionTrack.of(clip, id);
        if (next == null) return false;
        track = next;
        launcher = launcher(clip, next);
        rig.clearTrack();
        return true;
    }

    public void stop() { track = null; launcher = 0; rig.clearTrack(); }

    /**
     * Advances the camera to replay time {@code timeMs}. {@code rate} is replay milliseconds per wall millisecond (0 when
     * paused); {@code dt} is wall seconds for smoothing.
     */
    public int update(double timeMs, double rate, double dt, long nowNs) {
        if (track == null) return NONE;
        if (timeMs < track.startTime()) return BEFORE;
        if (timeMs < track.endTime()) {
            Vec3 p = vec(track.position(timeMs)), v = vec(track.velocity(timeMs));
            rig.follow(nowNs, dt, p, v.lengthSqr() > 1.0e-8 ? v : rig.chaseDirection(), v.scale(rate), 1.0, null);
            return FOLLOWING;
        }
        Vec3 end = vec(track.end());
        rig.linger(dt, end, rig.camera() != null ? rig.camera() : end.add(0, 3, -WeaponChaseRig.FOLLOW_BACK));
        if (timeMs - track.endTime() < LINGER_MS) return LINGER;
        return launcher > 0 ? RETURN : HOLD;
    }

    public Vec3 camera() { return rig.camera(); }
    public Vec3 lookAt() { return rig.lookAt(); }

    /** The newest projectile in flight at this frame (latest first sighting), or null. */
    public static UUID newest(ReplayClip clip, int frameIndex) {
        List<UUID> flying = flying(clip, frameIndex);
        if (flying.isEmpty()) return null;
        Map<UUID, Long> first = new HashMap<>();
        for (int i = 0; i <= frameIndex; i++) {
            ReplayFrame f = clip.frames().get(i);
            for (ReplayProjectile p : f.projectiles()) first.putIfAbsent(p.id(), f.timeMillis());
        }
        UUID best = null;
        for (UUID id : flying) if (best == null || first.get(id) > first.get(best)
                || (first.get(id).equals(first.get(best)) && id.compareTo(best) > 0)) best = id;
        return best;
    }

    /** The projectile after {@code current} in this frame (stable UUID order), wrapping; null when none fly. */
    public static UUID next(ReplayClip clip, int frameIndex, UUID current) {
        List<UUID> flying = flying(clip, frameIndex);
        if (flying.isEmpty()) return null;
        flying.sort(UUID::compareTo);
        int at = current == null ? -1 : flying.indexOf(current);
        return flying.get((at + 1) % flying.size());
    }

    private static List<UUID> flying(ReplayClip clip, int frameIndex) {
        List<UUID> out = new ArrayList<>();
        if (frameIndex < 0 || frameIndex >= clip.frames().size()) return out;
        // decoys (OBS-05) are drawn but never followed as munitions
        for (ReplayProjectile p : clip.frames().get(frameIndex).projectiles()) if (!ReplayDecoys.is(p.kind())) out.add(p.id());
        return out;
    }

    static long launcher(ReplayClip clip, ReplayMunitionTrack track) {
        int index = clip.floorFrame(track.startTime());
        if (index < 0) return 0;
        Map<Long, ReplayBody> bodies = new HashMap<>();
        for (ReplayBody b : clip.bodies()) bodies.put(b.id(), b);
        ReplayVec3 at = track.first();
        long best = 0;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (ReplayPose pose : clip.frames().get(index).poses()) {
            ReplayBody body = bodies.get(pose.id());
            if (body == null) continue;
            double scale = Math.max(len(pose.axisX()), Math.max(len(pose.axisY()), len(pose.axisZ())));
            double reach = Math.hypot(Math.hypot(body.sizeX(), body.sizeY()), body.sizeZ()) * .5 * scale + LAUNCH_INFLATE;
            double d = ReplayTrailWindow.distance(pose.position(), at);
            if (d <= reach && d < bestDistance) { bestDistance = d; best = pose.id(); }
        }
        return best;
    }

    private static double len(ReplayVec3 v) { return Math.hypot(Math.hypot(v.x(), v.y()), v.z()); }
    private static Vec3 vec(ReplayVec3 v) { return new Vec3(v.x(), v.y(), v.z()); }
}
