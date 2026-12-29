package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.flight.MunitionState;
import com.yourname.radaraddon.guidance.AgmSeaSkim;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.guidance.ProportionalNav;
import com.yourname.radaraddon.guidance.SurfacePassGate;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Sensor observations request steering. They do not inject speed or bypass the flight kernel. */
public final class OpticalSeekerAdapter {
    private OpticalSeekerAdapter() {}

    /** Revoke cached laser commands between raycasts. Other seekers keep their staggered cadence. */
    public static int runtimePeriod(Entity e) {
        OpticalFlightState s = OpticalWeaponService.state(e);
        return s != null && (s.context.mode() == WeaponSeekerMode.LASER || s.laserBomb)
                ? 1 : OpticalTuning.SEEKER_OBSERVATION_TICKS;
    }

    static Vec3 aim(ServerLevel level, Entity e, OpticalFlightState s) {
        long now = level.getGameTime();
        WeaponLaunchContext c = s.context;
        boolean lmur = e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity;
        if (lmur) {
            if (OpticalWeaponService.frozenLmurCue(s))
                return OpticalWeaponService.liveLmurCue(e, s) ? s.point : null;
            if (s.lost && s.anchor == null) return null;
            // One memory window for extrapolation, one more for reacquisition of the same anchor.
            if (s.anchor != null && now - s.observedTick > 2L * OpticalTuning.CUE_MEMORY_TICKS) {
                OpticalWeaponService.releaseLmurLock(e, s);
                return null;
            }
        }
        boolean gps = c.mode() == WeaponSeekerMode.GPS;
        var n = e.getPersistentData();
        // Only a dual-mode release records both the selected source and its cooperation group.
        if (gps && (c.laserSourceId() == null || !n.contains(LaserSpotGuidance.NBT_LASER_GROUP))) return c.aim();
        boolean laser = gps || c.mode() == WeaponSeekerMode.LASER;
        boolean heliLaser=laser && n.getBoolean("heli_laser");
        if(heliLaser) {
            if(n.getBoolean("heli_coast"))return null;
            long last=n.contains("heli_lit")?n.getLong("heli_lit"):c.observedTick();
            if(com.yourname.radaraddon.ai.tac.HeliRules.expired(last,now)){n.putBoolean("heli_coast",true);return null;}
        }
        // A switched-off laser, a destroyed anchor or a changed channel cancels the old cue even
        // between staggered observations. Temporary obstruction can only coast on measured history.
        boolean bomb = laser && !heliLaser && (gps || s.laserBomb);
        OpticalLaserSpot spot = null;
        if (laser) {
            var id = c.laserSourceId();
            if (bomb && n.hasUUID(LaserSpotGuidance.NBT_SPOT)) id = n.getUUID(LaserSpotGuidance.NBT_SPOT);
            spot = id == null ? null : OpticalLaserSources.get(level, id, c.laserCode());
            if (heliLaser) {
                if (spot == null || now - spot.tick() > 1) return null;
            } else {
                OpticalLaserSpot last = spot == null ? OpticalLaserSources.memory(level, id) : spot;
                boolean fromPod = n.getBoolean(LaserSpotGuidance.NBT_FROM_POD);
                boolean missing = last == null || (last.ownerShip() != 0
                        && com.yourname.radaraddon.vs2.VsPhysics.shipById(level, last.ownerShip()) == null);
                boolean wrongOwner = bomb && (last == null || !last.station()
                        || c.operator() == null || !c.operator().equals(last.operator()));
                boolean wrongSource = fromPod && (!n.hasUUID(LaserSpotGuidance.NBT_SPOT)
                        || last == null || !n.getUUID(LaserSpotGuidance.NBT_SPOT).equals(last.sourceId()));
                boolean wrongChannel = (bomb || fromPod) && (n.getInt(LaserSpotGuidance.NBT_LASER_CODE) != c.laserCode()
                        || !OpticalLaserSources.matches(last, c.laserCode(), n.getInt(LaserSpotGuidance.NBT_LASER_GROUP)));
                if (missing || wrongOwner || wrongSource || wrongChannel) {
                    LaserLockLedger.sample(level, c.operator(), id, e.getUUID(), missing && last != null ? "NO POD" : "CODE ERR");
                    s.captured = false; s.lost = true; s.point = null;
                    return gps && !fromPod ? c.aim() : null;
                }
                if (bomb && spot == null) spot = OpticalLaserSources.replacement(level, last);
            }
            double gate = OpticalTuning.FAR_LASER_RECEIVE;
            if (spot != null && LaserSpotGuidance.isFarLaserRocket(e)
                    && spot.point().distanceToSqr(e.position()) > gate * gate
                    && spot.origin().distanceToSqr(e.position()) > gate * gate) spot = null;
        }
        int period = heliLaser?1:OpticalTuning.SEEKER_OBSERVATION_TICKS;
        if (s.checkedTick == Long.MIN_VALUE || now != s.checkedTick
                && Math.floorMod(now, period) == Math.floorMod(e.getUUID().hashCode(), period)) {
            OpticalTargetRef ref = s.anchor;
            if (laser) {
                // Preserve a ship-local surface or entity offset; a world point inside a moving hull is air in the level.
                ref = spot == null ? null : spot.target();
            }
            if (ref == null) s.checkedTick = now;
            else {
                long skip = e.getPersistentData().getLong(BreadMissileVsSafety.NBT_LAUNCH_SHIP);
                OpticalRayBudget budget = OpticalRayBudget.of(level);
                OpticalObservation o = budget.observeShared(level, e.position(), ref, laser ? OpticalChannel.LASER : c.mode().channel(), skip, OpticalSensorSpec.WEAPON_SEEKER);
                // Budget exhausted this tick: coast on memory and look again next tick (checkedTick unchanged).
                if (o != null) {
                    s.checkedTick = now;
                    if (!usable(e, o, s.context.mode()) && ref.kind() == OpticalTargetKind.SHIP && !laser) {
                        OpticalObservation other = reanchor(level, e, s, ref, c.mode().channel(), skip, now, budget);
                        if (other != null) { o = other; s.anchor = other.target(); }
                    }
                    boolean captured = usable(e, o, s.context.mode());
                    if (lmur && !captured && "anchor_destroyed".equals(o.visibility().reason())) {
                        OpticalWeaponService.releaseLmurLock(e, s);
                        return null;
                    }
                    if (laser && spot != null) {
                        String failure = captured ? "" : o.position() != null && o.visibility().clear() ? "OUT FOV" : "BLOCKED";
                        LaserLockLedger.sample(level, c.operator(), spot.sourceId(), e.getUUID(), failure);
                        if (bomb && ("anchor_destroyed".equals(o.visibility().reason()) || "target_missing".equals(o.visibility().reason()))) {
                            s.captured = false; s.lost = true; s.point = null;
                            return gps && !n.getBoolean(LaserSpotGuidance.NBT_FROM_POD) ? c.aim() : null;
                        }
                    }
                    if (captured) {
                        if (bomb && (!n.hasUUID(LaserSpotGuidance.NBT_SPOT) || !spot.sourceId().equals(n.getUUID(LaserSpotGuidance.NBT_SPOT)))) {
                            n.putUUID(LaserSpotGuidance.NBT_SPOT, spot.sourceId());
                            n.putBoolean(LaserSpotGuidance.NBT_FROM_POD, true);
                        }
                        if (laser) LaserSpotGuidance.clearGps(n);
                        Vec3 velocity = o.velocity() == null ? Vec3.ZERO : o.velocity();
                        if(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.owns(e)&&ref.kind()==OpticalTargetKind.ENTITY)
                            velocity=com.yourname.radaraddon.ai.tac.HeliAgmGuidance.observedVelocity(s.point,s.observedTick,o.position(),now,s.velocity);
                        s.point = o.position(); s.velocity = velocity;
                        s.observedTick = now; s.lost = false; s.captured = true;
                        if (lmur) OpticalWeaponService.rememberLmurSample(e, s);
                    }
                }
            }
        }
        if(heliLaser) {
            if(!s.captured || s.observedTick!=now)return null;
            n.putLong("heli_lit",now);
            return s.point;
        }
        if (gps && !n.getBoolean(LaserSpotGuidance.NBT_FROM_POD)) return c.aim();
        if (gps && !s.captured) return null; // Reloaded laser mission has no fresh observation yet.
        long age = now - s.observedTick;
        int memory = lmur ? OpticalTuning.CUE_MEMORY_TICKS : OpticalTuning.memoryTicks(c.podCue(), s.captured);
        long ahead = OpticalTuning.extrapolationTicks(age, memory);
        // Final loss is honest: no point is returned and the caller coasts (FlightPublisher.hold) to burnout/fuze.
        if (s.point == null || ahead < 0) {
            s.lost = true;
            if (lmur) {
                s.point = null;
                s.captured = false;
            }
            return null;
        }
        // Laser loss uses a last-position memory, never hidden source/target coordinates or another emitter.
        // Before capture only the frozen launch cue is available; no live hidden-target updates.
        return s.point.add(s.velocity.scale(ahead / 20.0));
    }
    private static boolean usable(Entity e, OpticalObservation o, WeaponSeekerMode mode) {
        return o != null && o.position() != null && o.visibility().clear() && o.quality() > 0.0 && withinCone(e, o.position(), mode);
    }
    /**
     * Weapon-seeker re-anchor (pod root cause #3 of eo-gimbal-stab-track): a turning ship hides the tracked surface
     * point behind its own hull. Look along the last line and at the hull middle; accept only the same ship.
     */
    private static OpticalObservation reanchor(ServerLevel level, Entity e, OpticalFlightState s, OpticalTargetRef ref,
                                               OpticalChannel channel, long skip, long now, OpticalRayBudget budget) {
        Vec3 from = e.position();
        Vec3 last = s.point == null ? null : s.point.add(s.velocity.scale(Math.max(0, now - s.observedTick) / 20.0));
        for (Vec3 p : new Vec3[]{last, OpticalTargets.bodyCenter(level, ref)}) {
            if (p == null || !withinCone(e, p, s.context.mode()) || !budget.tryCharge(1)) continue;
            Vec3 d = p.subtract(from); double length = d.length(); if (length < 1) continue;
            OpticalObservation o = OpticalVisibilityService.acquire(level, from, d, length + 64, channel, skip, OpticalSensorSpec.WEAPON_SEEKER);
            if (o != null && o.target() != null && o.target().kind() == OpticalTargetKind.SHIP && o.target().shipId() == ref.shipId() && usable(e, o, s.context.mode())) return o;
        }
        return null;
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
    static boolean withinCone(Entity e, Vec3 target, WeaponSeekerMode mode) {
        double half = switch (mode) {
            case TV, LASER -> OpticalTuning.TV_LASER_FLIGHT_CONE_DEGREES;
            case VISIBLE -> com.yourname.radaraddon.guidance.optical.SeekerOpticalProfile.GEN3_IIR_32.halfConeDeg();
            default -> OpticalTuning.FLIGHT_CONE_DEGREES;
        };
        return withinCone(e, target, half);
    }
    public static boolean withinCone(Entity e, Vec3 target, double maxHalfAngleDeg) {
        Vec3 axis = e.getDeltaMovement();
        // Arrow yaw/pitch differ from camera angles. Use the stamped rail axis on release.
        if (e.tickCount < 12 && (FleetRound.of(e) == FleetRound.VIKHR
                || e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity)) {
            Vec3 launch = com.yourname.radaraddon.AamDropSafe.getLaunchDir(e);
            if (launch != null) axis = launch;
        } else if (axis == null || axis.lengthSqr() < 1.0e-8 || e.tickCount < 12) axis = e.getLookAngle();
        Vec3 line = target.subtract(e.position());
        double half = Double.isFinite(maxHalfAngleDeg) ? Math.max(1, Math.min(180, maxHalfAngleDeg)) : OpticalTuning.FLIGHT_CONE_DEGREES;
        return line.lengthSqr() < 1.0e-8 || axis == null || axis.lengthSqr() < 1.0e-8
                || axis.normalize().dot(line.normalize()) >= Math.cos(Math.toRadians(half));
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
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity lmur && lmur.stalled()) {
            FlightPublisher.hold(e);
            e.setNoGravity(false);
            return true;
        }
        if (manual(s, now)) {
            FlightPublisher.steer(e, s.manualDirection, MissileFlightProfiles.forEntity(e), false, 1.0e9, 0.0);
            return true;
        }
        Vec3 target = aim(level, e, s);
        if (target == null) { FlightPublisher.hold(e); return true; }
        Vec3 dir = command(level, e, target, s);
        if (dir == null) { FlightPublisher.hold(e); return true; }
        var profile = MissileFlightProfiles.forEntity(e);
        if (profile.useGravity() && (s.context.mode() == WeaponSeekerMode.LASER
                || e.getPersistentData().getBoolean(LaserSpotGuidance.NBT_FROM_POD))) profile = MissileFlightProfiles.bomb(true);
        double distance = e.position().distanceTo(target);
        FlightPublisher.steer(e, dir, profile, distance <= 80.0 || directDive(e, target), distance, 0.0);
        return true;
        } finally { EoDiagnostics.addSeeker(level,System.nanoTime()-start); }
    }
    private static boolean directDive(Entity e, Vec3 target) {
        return e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity
                && com.yourname.radaraddon.fleet.SpikeAttackPath.direct(Math.hypot(target.x-e.getX(),target.z-e.getZ()));
    }

    private static Vec3 command(ServerLevel level, Entity e, Vec3 target, OpticalFlightState s) {
        var profile = MissileFlightProfiles.forEntity(e);
        double horiz = Math.hypot(target.x - e.getX(), target.z - e.getZ());
        boolean skim = AgmSeaSkim.cruise(e, horiz), top = profile.topAttack() && horiz > 100.0;
        long identity = identity(s.context.target());
        if (SurfacePassGate.suppress(e, target, s.velocity, skim || top, identity)) return null;
        // Actual observed point, without terrain pull-up, loft or a second pitch limiter.
        if (directDive(e, target)) {
            Vec3 line = target.subtract(e.position());
            return line.lengthSqr() > 1e-10 ? line.normalize() : null;
        }
        if(e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity
                || e instanceof com.yourname.radaraddon.fleet.SpikeTvguidedEntity
                || com.yourname.radaraddon.fleet.FleetRound.of(e)==com.yourname.radaraddon.fleet.FleetRound.KH38MT)
            return com.yourname.radaraddon.fleet.FleetRadarGuidance.direction(e,target,s.velocity);
        if(com.yourname.radaraddon.ai.tac.HeliAgmGuidance.owns(e))
            return com.yourname.radaraddon.ai.tac.HeliAgmGuidance.direction(e,target,s.velocity);
        Vec3 shaped = skim ? AgmSeaSkim.cruiseAim(level, e, e.position(), target) : target;
        Vec3 direction = ProportionalNav.compute(e.position(), e.getDeltaMovement(), shaped,
                s.velocity, null, false, null).desiredDir();
        if (direction == null) direction = shaped.subtract(e.position());
        if (s.context.mode() == WeaponSeekerMode.LASER)
            direction = LaserSpotGuidance.laserCommand(e, shaped, direction);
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
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity lmur && lmur.stalled()) return;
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
