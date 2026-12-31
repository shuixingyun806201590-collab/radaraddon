package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** One trigger per hull and level, even while two flight controllers hand off. */
public final class AiCannonBridge {
    private long lastFire = -100, lastPulse = -100;
    private int sequence, burst;

    boolean expired(long now) { return now - lastFire > 100; }

    /** The sight solves for world velocity. Do not add the carrier velocity a second time. */
    public static int fire(ServerLevel level, Object ship, long id, AircraftCannonProfile gun,
                           Vec3 center, Vec3 axis, int remaining) {
        if (remaining <= 0 || id == 0 || !(axis.lengthSqr() > 1e-8)) return 0;
        var manager = AutocannonBallisticsManager.forLevel(level);
        var state = manager.aircraft.computeIfAbsent(id, key -> new AiCannonBridge());
        long now = level.getGameTime();
        axis = axis.normalize();
        Vec3 up = VsPhysics.directionToWorld(ship, new Vec3(0, 1, 0), false);
        Vec3 right = up == null ? Vec3.ZERO : axis.cross(up);
        if (right.lengthSqr() < 1e-8)
            right = axis.cross(Math.abs(axis.y) > .98 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0));
        right = right.normalize();
        int firstBore = state.sequence % CannonBores.count(gun);
        var traces = state.volley(manager, level.random, now, id, gun, center, axis, right, remaining);
        if (traces.isEmpty()) return 0;

        Vec3 first = traces.get(0).muzzle(), local = VsPhysics.pointToLocal(ship, first, false);
        var anchor = local == null ? ShipAnchorPoint.world(first.x, first.y, first.z)
                : new ShipAnchorPoint(id, local.x, local.y, local.z, first.x, first.y, first.z);
        var dimension = level.dimension().location();
        new CannonTracePacket(dimension, gun, traces, now).broadcast(level);
        new CannonFxPacket(gun, false, anchor, axis, right, Vec3.ZERO, id, traces.size(), firstBore).broadcast(level);
        if (state.pulse(now))
            new CannonAudioPacket(dimension, Long.MIN_VALUE ^ id, gun, CannonAudioPacket.FIRE, anchor).broadcast(level);
        return traces.size();
    }

    boolean pulse(long now) {
        if (now - lastPulse < CannonSoundRules.PULSE_TICKS) return false;
        lastPulse = now;
        return true;
    }

    List<CannonTracePacket.Trace> volley(AutocannonBallisticsManager manager, RandomSource random, long now,
                                       long id, AircraftCannonProfile gun, Vec3 center, Vec3 axis, Vec3 right, int remaining) {
        if (remaining <= 0 || now - lastFire < gun.interval) return List.of();
        if (now - lastFire > 1) burst = 0;
        var traces = new ArrayList<CannonTracePacket.Trace>(gun.volley);
        Vec3 up = right.cross(axis);
        for (int i = 0; i < Math.min(remaining, gun.volley); i++) {
            CannonAmmo ammo = (sequence & 1) == 0 ? CannonAmmo.HEI : CannonAmmo.API;
            int bore = sequence % CannonBores.count(gun);
            Vec3 muzzle = center.add(CannonBores.offset(gun, bore, right, up));
            double angle = random.nextDouble() * 2 * Math.PI;
            double radius = Math.tan(Math.toRadians(gun.spread(burst))) * Math.sqrt(random.nextDouble());
            Vec3 velocity = axis.add(right.scale(radius * Math.cos(angle))).add(up.scale(radius * Math.sin(angle)))
                    .normalize().scale(gun.speed(ammo));
            var shot = manager.launch(muzzle, velocity, id, null, gun, ammo, true);
            if (shot == null) break;
            traces.add(new CannonTracePacket.Trace(shot.getId(), muzzle, velocity, ammo, true));
            sequence = (sequence + 1) % CannonBores.count(gun);
            burst++;
            lastFire = now;
        }
        return traces;
    }
}
