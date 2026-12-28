package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.block.FarRocketPylonBlock;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.bread.cannon.RocketpodOps;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.bread.procedures.Rocket_trailProcedure;
import com.yourname.radaraddon.fleet.FleetLaunchGeometry;
import com.yourname.radaraddon.fleet.FleetLauncherKind;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.fleet.FleetRound;
import com.yourname.radaraddon.fleet.S25OPhysics;
import com.yourname.radaraddon.flight.EnvironmentSnapshot;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.FlightKernel;
import com.yourname.radaraddon.flight.FlightScratch;
import com.yourname.radaraddon.flight.FlightStepResult;
import com.yourname.radaraddon.flight.MunitionProfile;
import com.yourname.radaraddon.flight.MunitionState;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** One reusable prediction workspace per side. Contains no references to the level or entities. */
public final class RocketPrediction {
    private final RocketPath path = new RocketPath();
    private final MunitionProfile profile = MunitionProfile.prototypeRocket();
    private final MunitionState initial = profile.initialState(), empty = profile.initialState();
    private final FlightScratch scratch = new FlightScratch();
    private final FlightStepResult result = new FlightStepResult();
    private final EnvironmentSnapshot air = new EnvironmentSnapshot();
    private final FlightCommand command = new FlightCommand();
    private final Quaterniond orientation = new Quaterniond();
    Vec3 platform = Vec3.ZERO;
    int ticks;
    private boolean estimated;

    /** True only for an impact whose line of flight crossed unobserved terrain. */
    public boolean estimated() { return estimated; }

    private static double terrain(Level level, Vec3 last) {
        int y = LoadedBlocks.height(level, Heightmap.Types.MOTION_BLOCKING, Mth.floor(last.x), Mth.floor(last.z));
        // Empty columns in test worlds and columns outside the view are not the build floor.
        return y != LoadedBlocks.NOT_LOADED && y > level.getMinBuildHeight() && y < last.y
                ? y : Math.min(level.getSeaLevel(), last.y - 1);
    }

    public Vec3 solve(Level level, BlockPos pos, byte rackKind, boolean logical) {
        platform = Vec3.ZERO;
        ticks = 0;
        estimated = false;
        if (!VsPhysics.isLiveLevel(level) || !level.hasChunkAt(pos)) return null;
        var state = level.getBlockState(pos);
        if (state.isAir() || !LaserPodRackScan.isRocketKind(rackKind)) return null;
        byte kind = FleetRackKinds.base(rackKind);
        boolean heavy = kind == LaserPodRackScan.KIND_S25O;
        boolean pod = RocketpodOps.isRocketKind(kind);
        if (pod && !RocketpodOps.isFamily(state.getBlock())) return null;
        Object ship = VsPhysics.shipAt(level, pos);
        var face = RackVsLaunch.facing(state);
        Vec3 axis = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 local;
        double speed, range, cap, fall;
        int limit;
        if (heavy) {
            local = Vec3.atCenterOf(pos).add(FleetLaunchGeometry.rotate(
                    FleetLaunchGeometry.offset(FleetLauncherKind.O25, 0), face))
                    .subtract(axis.scale(FleetRound.S25O.halfLength()));
            speed = S25OPhysics.MUZZLE_SPEED;
            range = S25OPhysics.RANGE; cap = S25OPhysics.MAX_SPEED;
            fall = S25OPhysics.GRAVITY; limit = S25OPhysics.MAX_AGE;
        } else {
            local = Vec3.atCenterOf(pos).add(axis.scale(2.6)).add(0,pod ? -1.5 : 0,0);
            axis = axis.add(0, RackVsLaunch.pitchBiasAt(level,pos.getX(),pos.getY(),pos.getZ()),0).normalize();
            if (pod) {
                speed = RocketpodOps.muzzleSpeed(kind); cap = RocketpodOps.motorCap(kind);
                range = 1400; fall = Rocket_trailProcedure.CRUISE_GRAVITY;
                limit = Rocket_trailProcedure.LIFE_TICKS;
            } else if (state.getBlock() instanceof FarRocketPylonBlock pylon) {
                speed = pylon.kind().speed; cap = Double.POSITIVE_INFINITY;
                range = FarRocketOps.ENVELOPE_M; fall = -FarRocketOps.GRAVITY;
                limit = FarRocketOps.LIFE_TICKS;
            } else return null;
        }
        Vec3 from = ship == null ? local : VsPhysics.pointToWorld(ship,local,false);
        Vec3 dir = ship == null ? axis : VsPhysics.directionToWorld(ship,axis,false);
        if (from == null || dir == null || !Double.isFinite(from.lengthSqr()) || !(dir.lengthSqr() > .01)) return null;
        dir = dir.normalize();
        Vec3 velocity = VsPhysics.pointVelocity(ship,from);
        if (velocity == null || !Double.isFinite(velocity.lengthSqr())) return null;
        Vec3 carry = velocity.scale(.05);
        platform = carry;
        if (pod) speed += .32 + Math.min(1.8,carry.length()*.55);
        Vec3 v = dir.scale(speed).add(carry);
        from = from.add(dir.scale(.55));
        path.reset(from.x,from.y,from.z,v.x,v.y,v.z);
        if (pod && logical) {
            limit = (int) Math.ceil(profile.lifetimeSeconds * 20);
            initial.copyFrom(empty);
            initial.positionX = from.x; initial.positionY = from.y; initial.positionZ = from.z;
            initial.velocityX = v.x*20; initial.velocityY = v.y*20; initial.velocityZ = v.z*20;
            // The logical representation adopts the projectile orientation after platform inertia.
            if (v.lengthSqr() < 1e-8) return null;
            orientation.rotationTo(0,0,1,v.x,v.y,v.z);
            initial.quaternionX = orientation.x; initial.quaternionY = orientation.y;
            initial.quaternionZ = orientation.z; initial.quaternionW = orientation.w;
        }
        double plane = Double.NaN;
        double previousDistance = 0;
        int last = 0;
        try (ShipRayQuery ignored = ShipRayQuery.open()) {
            while (path.age < limit && path.distance < range) {
                if (pod && logical) {
                    // Default EnvironmentSnapshot has zero gusts. No world seed is transmitted to the client.
                    FlightKernel.sampleEnvironment(0,level.getGameTime()+path.age,initial.positionY,air);
                    FlightKernel.step(profile, initial, command, air, result, scratch);
                    if (!result.valid) return null;
                    initial.copyFrom(result.nextState);
                    double a=initial.positionX-path.x, b=initial.positionY-path.y, c=initial.positionZ-path.z;
                    path.distance+=Math.sqrt(a*a+b*b+c*c);
                    path.x=initial.positionX; path.y=initial.positionY; path.z=initial.positionZ;
                    path.age++;
                } else path.advance(heavy,cap,pod ? Rocket_trailProcedure.MOTOR_TICKS : 0,
                        Rocket_trailProcedure.MOTOR_BOOST,pod ? Rocket_trailProcedure.CRUISE_DRAG : 1,fall);
                if (!Double.isFinite(path.distance)) return null;
                boolean stop = path.y < level.getMinBuildHeight() || path.distance >= range || path.age >= limit;
                // Group the near-linear ticks. Sub-block sag, one world-only clip per segment.
                if (!stop && path.age-last < (pod && !logical ? 8 : 4)) continue;
                Vec3 end = new Vec3(path.x,path.y,path.z);
                // Clip the final chord at the actual travel limit, including for an estimated fix.
                if (path.distance > range) end = from.lerp(end, (range-previousDistance)/(path.distance-previousDistance));
                previousDistance = path.distance;
                var hit = WorldShipRayClip.clipWorld(level,from,end);
                Vec3 until = hit.location();
                boolean loaded = WorldShipRayClip.loadedColumns(level,from,until);
                if (!loaded) {
                    if (Double.isNaN(plane)) plane = terrain(level,from);
                    // Do not extend the line of sight. Keep integrating the same motor, drag,
                    // carrier inertia and gravity until the descending trajectory crosses the plane.
                    double crossing = RocketPath.crossing(from.y,until.y,plane);
                    if (crossing >= 0) {
                        ticks = path.age;
                        estimated = true;
                        return from.lerp(until,crossing);
                    }
                }
                if (!hit.miss()) {
                    ticks = path.age;
                    estimated = !Double.isNaN(plane);
                    return until;
                }
                if (stop) return null;
                from=end;
                last=path.age;
            }
        }
        return null;
    }
}
