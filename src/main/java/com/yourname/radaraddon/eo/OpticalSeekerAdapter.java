package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.flight.MunitionState;
import com.yourname.radaraddon.guidance.AgmSeaSkim;
import com.yourname.radaraddon.guidance.ProportionalNav;
import com.yourname.radaraddon.guidance.SurfacePassGate;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Sensor observations request steering. They do not inject speed or bypass the flight kernel. */
public final class OpticalSeekerAdapter {
    private OpticalSeekerAdapter() {}
    private static final int OBSERVATION_TICKS = 2, MEMORY_TICKS = 20;

    static Vec3 aim(ServerLevel level, Entity e, OpticalFlightState s) {
        long now = level.getGameTime();
        WeaponLaunchContext c = s.context;
        if (c.mode() == WeaponSeekerMode.GPS) return c.aim();
        if (s.checkedTick == Long.MIN_VALUE || now != s.checkedTick
                && Math.floorMod(now, OBSERVATION_TICKS) == Math.floorMod(e.getUUID().hashCode(), OBSERVATION_TICKS)) {
            s.checkedTick = now;
            OpticalTargetRef ref = c.target();
            if (c.mode() == WeaponSeekerMode.LASER) {
                OpticalLaserSpot spot = c.laserSourceId() == null ? null : OpticalLaserSources.get(level, c.laserSourceId(), c.laserCode());
                if (spot != null && com.yourname.radaraddon.guidance.LaserSpotGuidance.isFarLaserRocket(e)
                        && spot.point().distanceToSqr(e.position()) > 600.0 * 600.0
                        && spot.origin().distanceToSqr(e.position()) > 600.0 * 600.0) spot = null;
                // Preserve a ship-local surface or entity offset; a world point inside a moving hull is air in the level.
                ref = spot == null ? null : spot.target();
            }
            if (ref != null) {
                long skip = e.getPersistentData().getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
                OpticalObservation o = OpticalVisibilityService.observe(level, e.position(), ref, c.mode().channel(), skip);
                if (o != null && o.position() != null && o.visibility().clear() && o.quality() > 0.0 && withinCone(e, o.position())) {
                    s.point = o.position(); s.velocity = o.velocity() == null ? Vec3.ZERO : o.velocity();
                    s.observedTick = now; s.lost = false; s.captured = true;
                }
            }
        }
        long age = now - s.observedTick;
        int memory = c.podCue() && !s.captured ? 120 : MEMORY_TICKS;
        if (s.point == null || age < 0 || age > memory) { s.lost = true; return null; }
        // Laser loss uses a last-position memory, never hidden source/target coordinates or another emitter.
        // Before capture only the frozen launch cue is available; no live hidden-target updates.
        return s.point.add(s.velocity.scale(Math.min(age, MEMORY_TICKS) / 20.0));
    }
    /** Observation-only bridge for weapons which already own a specialized ballistic integrator. */
    public static Vec3 observedAim(Entity e) {
        if (e == null || !(e.level() instanceof ServerLevel level)) return null;
        long start=System.nanoTime();
        try {
            OpticalFlightState state = OpticalWeaponService.state(e);
            return state == null ? null : aim(level, e, state);
        } finally { EoDiagnostics.addSeeker(level,System.nanoTime()-start); }
    }
    private static boolean withinCone(Entity e, Vec3 target) {
        Vec3 axis = e.getDeltaMovement();
        if (axis == null || axis.lengthSqr() < 1.0e-8 || e.tickCount < 12) axis = e.getLookAngle();
        Vec3 line = target.subtract(e.position());
        return line.lengthSqr() < 1.0e-8 || axis.lengthSqr() < 1.0e-8 || axis.normalize().dot(line.normalize()) >= 0.5;
    }
    /** Entity path. true also means lost/corrupt EO ownership: callers must not fall back to radar. */
    public static boolean guide(Entity e) {
        if (!OpticalWeaponService.owns(e)) return false;
        if (!(e.level() instanceof ServerLevel level)) return true;
        long start=System.nanoTime();
        try {
        if (MunitionRuntime.live(e) != null) return true;
        OpticalFlightState s = OpticalWeaponService.state(e);
        if (s == null) { FlightPublisher.hold(e); return true; }
        long now = level.getGameTime();
        if (s.guidedTick == now) return true;
        s.guidedTick = now;
        if (manual(s, now)) {
            FlightPublisher.steer(e, s.manualDirection, MissileFlightProfiles.forEntity(e), false, 1.0e9, 0.0);
            return true;
        }
        Vec3 target = aim(level, e, s);
        if (target == null) { FlightPublisher.hold(e); return true; }
        Vec3 dir = command(level, e, target, s);
        if (dir == null) { FlightPublisher.hold(e); return true; }
        FlightPublisher.steer(e, dir, MissileFlightProfiles.forEntity(e), e.position().distanceTo(target) <= 80.0,
                e.position().distanceTo(target), 0.0);
        return true;
        } finally { EoDiagnostics.addSeeker(level,System.nanoTime()-start); }
    }
    private static Vec3 command(ServerLevel level, Entity e, Vec3 target, OpticalFlightState s) {
        var profile = MissileFlightProfiles.forEntity(e);
        double horiz = Math.hypot(target.x - e.getX(), target.z - e.getZ());
        boolean skim = AgmSeaSkim.cruise(e, horiz), top = profile.topAttack() && horiz > 100.0;
        long identity = identity(s.context.target());
        if (SurfacePassGate.suppress(e, target, s.velocity, skim || top, identity)) return null;
        if(e instanceof com.yourname.radaraddon.fleet.SpikeTvguidedEntity
                || com.yourname.radaraddon.fleet.FleetRound.of(e)==com.yourname.radaraddon.fleet.FleetRound.KH38MT)
            return com.yourname.radaraddon.fleet.FleetRadarGuidance.direction(e,target,s.velocity);
        Vec3 shaped = skim ? AgmSeaSkim.cruiseAim(level, e, e.position(), target) : target;
        Vec3 direction = ProportionalNav.compute(e.position(), e.getDeltaMovement(), shaped,
                s.velocity, null, false, null).desiredDir();
        if (direction == null) direction = shaped.subtract(e.position());
        if (profile.topAttack()) {
            double age = e.getPersistentData().getDouble("fadongji");
            if (age < 10 || top) direction = new Vec3(direction.x, 0.0, direction.z);
            if (age >= 10 && age <= 30) direction = new Vec3(direction.x, 0.5, direction.z);
        }
        return direction.lengthSqr() > 1.0e-10 ? direction.normalize() : null;
    }
    private static long identity(OpticalTargetRef ref) {
        if (ref == null) return 0;
        if (ref.shipId() != 0L) return ref.shipId();
        if (ref.entityId() != null) return ref.entityId().getMostSignificantBits() ^ ref.entityId().getLeastSignificantBits();
        long hash = ref.point().hashCode(); return hash == 0 ? -1 : -Math.abs(hash);
    }
    /** Runtime path; the runtime continues to own integration, collisions and fuel exactly once. */
    public static void observe(ServerLevel level, Entity e, MunitionState state, FlightCommand command) {
        long start=System.nanoTime();
        try {
        command.guidance.clear();
        OpticalFlightState s = OpticalWeaponService.state(e);
        if (s == null) return;
        if (manual(s, level.getGameTime())) {
            Vec3 dir = s.manualDirection;
            command.guidance.set(dir.x, dir.y, dir.z, true, Math.PI,
                    state.elapsedSeconds + Math.min(.25, (s.manualExpires - level.getGameTime() + 1) / 20.0));
            return;
        }
        Vec3 target = aim(level, e, s);
        if (target == null) return;
        Vec3 dir = command(level, e, target, s);
        if (dir != null) command.guidance.set(dir.x, dir.y, dir.z, true, Math.PI, state.elapsedSeconds + 0.3);
        } finally { EoDiagnostics.addSeeker(level,System.nanoTime()-start); }
    }
    private static boolean manual(OpticalFlightState state, long now) {
        return state.context.mode() == WeaponSeekerMode.TV && state.manualDirection != null && now <= state.manualExpires;
    }
}
