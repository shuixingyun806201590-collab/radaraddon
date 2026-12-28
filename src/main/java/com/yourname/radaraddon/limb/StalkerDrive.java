package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.crew.CrewDrive;
import com.yourname.radaraddon.limb.core.CoreCommand;
import com.yourname.radaraddon.limb.core.CoreGround;
import com.yourname.radaraddon.limb.core.CoreHull;
import com.yourname.radaraddon.limb.core.CorePlanner;
import com.yourname.radaraddon.limb.core.CoreState;
import com.yourname.radaraddon.limb.core.CoreTargets;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * A short-lived navigation request on a real legged walker. Consumed at the same point as a
 * seated pilot, before CorePlanner and its grip assistant. No direct joint or force writes.
 */
final class StalkerDrive {
    private final StalkerPath path = new StalkerPath();
    private static final double CLIMB_SPEED = 1.6;
    private LimbCoreWalker walker;
    private StalkerBrain brain;
    private StalkerSense sense;
    private StalkerLeap leap;
    private long refreshed, nextScan, targetUntil;
    private int previousState = -1;
    private double targetX = Double.NaN, targetZ = Double.NaN;
    private boolean started, recovered, retreat, climbing, moving;

    private Vec3 road;
    private long roadUntil;

    void waypoint(Vec3 at,long until) {
        road=at;
        roadUntil=until;
    }

    boolean moving() { return moving; }
    boolean climbing() { return climbing; }

    void tick(ServerLevel level, Object ship, BlockPos base, Vec3 origin, Vec3 target, StalkerBrain brain,
              StalkerSense s, StalkerLeap leap) {
        if (!VsPhysics.isLiveLevel(level) || ship == null || base == null || origin == null
                || !Double.isFinite(origin.x + origin.y + origin.z)) {
            stop();
            return;
        }
        long id = VsPhysics.shipId(ship), now = level.getGameTime();
        if (id <= 0 || taken(level, ship, id)) {
            stop();
            return;
        }
        LimbCoreWalker w = LimbCoreWalkers.walker(id);
        if (walker != w) stop();
        if (w == null || w.stalker != null && w.stalker != this) return;
        // The first physics step must publish its contacts before any walk command can start.
        if (walker == null) VsPhysics.wake(ship);
        walker = w;
        w.stalker = this;
        this.brain = brain;
        sense = s;
        this.leap = leap;
        refreshed = now;
        if (s.visible && target != null && Double.isFinite(target.x + target.z)) {
            targetX = target.x;
            targetZ = target.z;
            targetUntil = now + StalkerBrain.MEMORY;
        } else if (now > targetUntil && Double.isFinite(targetX)) {
            targetX = targetZ = Double.NaN;
            nextScan = now;
        }
    }

    private static boolean taken(ServerLevel level, Object ship, long id) {
        return LimbDrive.drives(id) || LimbCoreWalkers.navigating(id) || LimbCrawl.BY_SHIP.containsKey(id)
                || CrewDrive.intent(id) != null || CrewDrive.backend().aiCore(level, ship);
    }

    void stop() {
        if (walker != null && walker.stalker == this) {
            walker.stalker = null;
            if (walker.planner() != null) walker.planner().stalkerGait = false;
            if (walker.pilot == null && !LimbDrive.drives(walker.ship)) {
                brake(walker.cmd);
                walker.cmd.manual = false;
            }
        }
        road=null;
        walker = null;
        leap = null;
        targetX = targetZ = Double.NaN;
        moving = climbing = started = recovered = false;
        previousState = -1;
    }

    private static void brake(CoreCommand cmd) {
        cmd.flight = null;
        cmd.compress = false;
        cmd.pitchDeg = cmd.chargeX = cmd.chargeZ = 0;
        cmd.brake = true;
        cmd.speed = cmd.side = cmd.turn = 0;
        cmd.manual = true;
        cmd.low = cmd.dash = cmd.jump = cmd.lie = false;
    }

    void step(ServerLevel level, Object ship, CoreState s, CoreGround ground, CoreHull hull) {
        long now = level.getGameTime();
        if (now - refreshed > 1 || now < refreshed || taken(level, ship, walker.ship)) {
            stop();
            return;
        }
        CorePlanner plan = walker.planner();
        CoreCommand cmd = walker.cmd;
        walker.cmdTick = now;
        brake(cmd);
        moving = climbing = false;
        if (leap != null && leap.busy()) {
            cmd.low = cmd.compress = leap.crouch();
            cmd.flight = leap.flight();
            leap.lean(cmd,s);
            return;
        }
        int usable = 0;
        for (int mode : plan.mode) if (mode != CoreTargets.FOOT_LOST) usable++;
        if (usable < 3 || sense.lostLegs >= 2 || hull == null) {
            cmd.manual = false;
            return;
        }
        if (!plan.impaired()) recovered = false;
        if (plan.lying()) {
            // A leg lost mid-stride may leave just one contact until the swinging pair lands.
            if (!started && usable >= 4 && sense.lostLegs == 0) {
                plan.standUp(s, ground);
                walker.riseUntil = now + LimbCoreWalkers.RISE_TICKS;
                VsPhysics.wake(ship);
                started = true;
            } else if (!recovered && plan.recoverTripod(s, ground, hull)) {
                walker.riseUntil = now + LimbCoreWalkers.RISE_TICKS;
                VsPhysics.wake(ship);
                recovered = true;
            }
            return;
        }
        started = true;
        if (now < walker.riseUntil || hull.lastUsed < 2 || plan.falling || plan.jump != CorePlanner.JUMP_NONE) return;
        var core=StalkerCore.bound(walker.ship);
        if(core!=null && core.descending())return;
        boolean urban=core!=null && core.urban();
        boolean hurt = sense.lostLegs > 0 || plan.impaired();
        climbing = plan.wallW > .01 || Double.isFinite(plan.cornerTh);
        cmd.low = !climbing && (brain.state == StalkerBrain.STALK || brain.state == StalkerBrain.STARE || hurt
                || leap != null && (sense.depression || sense.diving || sense.stomping || sense.visible && sense.combatRange <= 38));
        if (!climbing && !hurt && leap!=null) {
            cmd.pitchDeg=brain.pitch(sense);
            if (brain.band==StalkerBrain.DIVE && !sense.heavy && !sense.busy && Double.isFinite(targetX+targetZ)) {
                double[] nose=s.dirToWorld(cmd.dir);
                double tx=targetX-s.p[0],tz=targetZ-s.p[2];
                double angle=Math.atan2(nose[0]*tz-nose[2]*tx,nose[0]*tx+nose[2]*tz);
                cmd.turn=Math.max(-56,Math.min(56,Math.toDegrees(angle)*2.6));
            }
            if (sense.stomping) {
                cmd.turn=0;
                cmd.compress=true;
                cmd.pitchDeg=-12;
                return;
            }
        }
        // Guard a roof or a stable plane. A validated herder leap above always has priority.
        if(urban && !Double.isFinite(plan.cornerTh) && (climbing || !Double.isFinite(targetX)
                || sense.visible || Math.hypot(targetX-s.p[0],targetZ-s.p[2])>40))return;
        if (!(brain.speed > 0) || !Double.isFinite(brain.speed) || brain.feint || brain.state == StalkerBrain.STARE) return;
        if (climbing) {
            // Maintain forward around the surface tangent. A horizontal yaw is singular on a vertical wall.
            if (!hurt) {
                cmd.brake = false;
                cmd.speed = brain.retreat ? -.52 : CLIMB_SPEED;
                moving = true;
            }
            nextScan = now;
            return;
        }
        double[] face = s.dirToWorld(cmd.dir);
        double len = Math.hypot(face[0], face[2]);
        if (!(len > .25)) return;
        double fx = face[0] / len, fz = face[2] / len;
        if (now >= nextScan || previousState != brain.state || retreat != brain.retreat) {
            nextScan = now + StalkerPath.SCAN_TICKS;
            previousState = brain.state;
            retreat = brain.retreat;
            boolean large = walker.stalkerForward != null;
            double width = large ? 5.5 : 1, rise = 8, footSpan = 0;
            for (var leg : plan.legs) {
                double hip = (leg.hip[0]-s.comB[0])*cmd.dir[2] - (leg.hip[2]-s.comB[2])*cmd.dir[0];
                width = Math.max(width, Math.abs(hip));
                if (large) {
                    double out = leg.fwd[0]*cmd.dir[2] - leg.fwd[2]*cmd.dir[0];
                    footSpan = Math.max(footSpan, Math.abs(hip + leg.standOut*out));
                }
                // Leave travel for the rear pair to unweight and the front pair to get over the lip.
                rise = Math.min(rise, leg.reachMax * .57);
            }
            // Travel is not a combat target. A lock, jump or last seen enemy always takes precedence.
            boolean ordered=road!=null && now<=roadUntil && !Double.isFinite(targetX);
            path.roadX=ordered ? road.x : Double.NaN;
            path.roadZ=ordered ? road.z : Double.NaN;
            path.choose(ground, s.p[0], s.p[2], fx, fz, width, rise, targetX, targetZ, brain, sense, footSpan);
        }
        if (!path.valid || path.wall && hurt) return;
        double angle = Math.atan2(fx*path.z - fz*path.x, fx*path.x + fz*path.z);
        boolean reverse = retreat && Math.abs(angle) > Math.PI * .5;
        if (reverse) angle -= Math.copySign(Math.PI, angle);
        double rate = hurt ? 7 : 62;
        double yaw=angle;
        if (leap!=null && !hurt && !path.wall && !path.align && sense.visible && !sense.heavy
                && brain.band!=StalkerBrain.SEEK && Double.isFinite(targetX+targetZ)) {
            double tx=targetX-s.p[0], tz=targetZ-s.p[2];
            yaw=Math.atan2(fx*tz-fz*tx,fx*tx+fz*tz);
        }
        cmd.turn = Math.max(-rate, Math.min(rate, Math.toDegrees(yaw) * 2.6));
        if (path.wall) { cmd.low=false; cmd.pitchDeg=0; }
        double speed = path.wall ? CLIMB_SPEED : Math.min(hurt ? brain.speed * .54 : brain.speed, hurt ? .85 : 4.0);
        if(urban && !path.wall){
            double next=ground.top((int)Math.floor(s.p[0]+path.x*12),(int)Math.floor(s.p[2]+path.z*12));
            if(!Double.isFinite(next) || s.p[1]-plan.h0-next>2)return;
            speed=Math.min(speed,1.4);
        }
        cmd.brake = false;
        // Align to the wall first. On flat ground a healthy walker may strafe around a firing arc.
        if (hurt || path.wall || path.align) {
            if (Math.abs(angle) < (hurt ? 1.15 : .42)) cmd.speed = (reverse ? -speed : speed) * Math.cos(angle);
        } else {
            double v = reverse ? -speed : speed;
            cmd.speed = v * Math.cos(angle);
            cmd.side = v * Math.sin(angle);
        }
        moving = Math.hypot(cmd.speed, cmd.side) > .08 || Math.abs(cmd.turn) > 1;
    }
}
