package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.GroundState;
import com.yourname.radaraddon.ai.ground.GroundTacCrew;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.ai.ground.tac.GroundBoundRole;
import com.yourname.radaraddon.ai.ground.tac.GroundPlanner;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;
import com.yourname.radaraddon.ai.ground.tac.GroundPush;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import com.yourname.radaraddon.vehicle.wheel.TrackRowWatch;
import net.minecraft.world.phys.Vec3;

import static com.yourname.radaraddon.ai.ground.guards.GroundManeuver.*;
import static com.yourname.radaraddon.ai.ground.guards.GroundGuardRoute.*;

/** Transient, per physical core. Remembered coordinates can complete a maneuver but never authorize firing. */
final class GroundGuardMotion {
    static final GroundTacRules RULES = new GroundTacRules();
    final GroundGuardState s;
    final GroundTacCrew crew;
    final GroundPlatoonNet local = new GroundPlatoonNet();
    final long[] seen = new long[6], seenAt = new long[6];
    final GroundGuardState[] roster = new GroundGuardState[4];
    GroundPlatoonNet net;
    GroundBoundRole role = GroundBoundRole.DEFEND;
    GroundManeuver move = FREE;
    GroundIfvTarget threat;
    Vec3 goal, firingPoint, axis;
    // The route owner sends a heartbeat AFTER the core tick. A missing owner
    // relinquishes the hull on the next tick; the cannon never depends on it.
    long routeAt = Long.MIN_VALUE;
    double wing;
    long lastContact, firedAt = -999, started, cool, nextProbe, stable, assigned, smokeAt = -999;
    long lastBlocked = -999, lastCrew, killed;
    int tries, blocks, slot, flank = 1;
    boolean manualDriver, autonomous, shot, settled, screen;
    private double previous, lastAngle;
    private long progress;
    private final GroundGuardPivot pivot = new GroundGuardPivot();

    GroundGuardMotion(GroundGuardState s) {
        this.s = s;
        crew = new GroundTacCrew(s.shipId);
    }

    void sight(GroundIfvTarget c, long now) {
        if (c == null || !c.armored() || c.shipId() <= 0) return;
        int oldest = 0;
        for (int i = 0; i < seen.length; i++) {
            if (seen[i] == c.shipId()) { oldest = i; break; }
            if (seenAt[i] < seenAt[oldest]) oldest = i;
        }
        seen[oldest] = c.shipId();
        seenAt[oldest] = now;
    }

    void contact(GroundIfvTarget c, long now) {
        if (c == null) { stable = 0; return; }
        if (threat == null || !threat.key().equals(c.key())) {
            tries = blocks = 0;
            stable = 0;
            pivot.clear();
        }
        threat = c;
        lastContact = now;
        sight(c, now);
        if (stable == 0) stable = now;
    }

    void cancel() {
        pivot.clear();
        routeAt = Long.MIN_VALUE;
        wing = 0;
        autonomous = shot = screen = false;
        threat = null;
        tries = blocks = 0;
        stable = lastContact = assigned = killed = 0;
        cool = nextProbe = lastCrew = 0;
        axis = firingPoint = null;
        smokeAt = firedAt = lastBlocked = -999;
        java.util.Arrays.fill(seen, 0);
        java.util.Arrays.fill(roster, null);
        local.bounds.clear();
        assign(null, 0, GroundBoundRole.DEFEND);
        free();
    }

    void assign(GroundPlatoonNet group, int index, GroundBoundRole next) {
        if (group != net || next != role || index != slot) {
            if (role == GroundBoundRole.BOUND || next == GroundBoundRole.BOUND) free();
            slot = index;
            role = next;
            net = group;
        }
    }

    void fired(long now) {
        firedAt = now;
        tries = blocks = 0;
        shot = GroundGuardRules.cannon(s.model);
        if (move == CREST) finishCrest(now);
    }

    private void finishCrest(long now) {
        if (role == GroundBoundRole.BOUND) leg(SETTLE, s.center, now);
        else free();
    }

    boolean blocked(long now, GroundIfvTarget c, Vec3 muzzle, boolean limited) {
        if (!autonomous || !mobile() || now < cool || tries >= GroundGuardRules.CREST_TRIES
                || move != FREE && move != CREST && move != SETTLE || role == GroundBoundRole.BOUND && move == FREE) return false;
        if (now - lastBlocked != 1) blocks = 0;
        lastBlocked = now;
        if (++blocks < GroundGuardRules.CREST_TICKS) return false;
        if (move == CREST) return true;
        var p = c.position();
        var eye = s.look;
        if (!s.sight.rayClear(eye.x, eye.y, eye.z, p.x, p.y, p.z)) return false;
        Vec3 end = muzzle.add(p.subtract(muzzle).normalize().scale(14));
        if (!limited && s.terrain.rayClear(muzzle.x, muzzle.y, muzzle.z, end.x, end.y, end.z)) return false;
        nextProbe = now + 1;
        return true;
    }

    boolean mobile() {
        return autonomous && health() >= GroundGuardRules.MIN_MOBILE_HP && TrackRowWatch.disabled(s.shipId) == 0;
    }

    private double health() {
        return Math.min(crew.hp(), 1 - GroundGuardCasualties.wear(s.level,s.shipId));
    }

    boolean supplied() {
        return health() >= .68 && s.gun != null && s.gun.available()
                && (!(s.gun instanceof GroundGuardCannon c) || c.ammunition() >= 2);
    }

    void free() {
        move = FREE;
        goal = null;
        settled = false;
    }

    void abort(long now) {
        free();
        shot = false;
        nextProbe = blocks = 0;
        cool = now + 70;
    }

    private void leg(GroundManeuver next, Vec3 to, long now) {
        move = next;
        goal = to;
        progress = started = now;
        previous = flat(to.subtract(s.center)).length();
        lastAngle = Double.NaN;
        settled = false;
    }

    private boolean safe(GroundModel m, Vec3 to) {
        return spaced(to, s.center, net, slot, RULES, m.width + 2) && clear(s, m, to, 55);
    }

    private boolean cover(GroundState hull, GroundModel m, long now) {
        if (axis.dot(new Vec3(Math.sin(hull.yaw()), 0, -Math.cos(hull.yaw()))) < .72) return false;
        var p = s.center;
        double surface = s.terrain.ground(p.x, p.z);
        var lip = p.add(axis.scale(5));
        double ridge = s.terrain.ground(lip.x, lip.z);
        for (int length : new int[]{6, 4, 8}) {
            var to = p.subtract(axis.scale(length));
            double back = s.terrain.ground(to.x, to.z);
            if (!(Math.max(surface, ridge) - back >= .7) || !safe(m, to)) continue;
            firingPoint = p;
            leg(REVERSE, to, now);
            return true;
        }
        return false;
    }

    private boolean advance(GroundModel m, long now) {
        boolean push = net.bounds.phase() == GroundPush.ASSAULT;
        var p = s.center;
        double range = flat(threat.position().subtract(p)).length();
        double forward = GroundPlanner.boundForward(RULES, net.bounds.phase(), range, GroundGuardRules.BOUND_DISTANCE);
        if (forward == 0) return false;
        var right = new Vec3(-axis.z, 0, axis.x);
        int sign = (slot & 1) == 0 ? 1 : -1;
        Vec3 best = null;
        double score = -Double.MAX_VALUE;
        for (double lateral : new double[]{sign * (push ? 18 : 9), 0, -sign * 10}) {
            var to = p.add(axis.scale(forward)).add(right.scale(lateral));
            if (flat(to.subtract(p)).length() < 35 || !safe(m, to)) continue;
            var lip = to.add(axis.scale(5));
            double y = s.terrain.ground(to.x, to.z);
            double rise = s.terrain.ground(lip.x, lip.z) - y;
            double value = (rise >= .5 && rise <= 1.5 ? 3 : 0) + y * .3 + (push ? .04 : -.02) * Math.abs(lateral);
            if (value > score) { best = to; score = value; }
        }
        if (best == null) return false;
        leg(ADVANCE, best, now);
        net.spotX[slot] = best.x;
        net.spotZ[slot] = best.z;
        return true;
    }

    private boolean shortMove(GroundModel m, long now, boolean crest) {
        var right = new Vec3(-axis.z, 0, axis.x);
        var p = crest ? s.center.add(axis.scale(tries == 0 ? 3 : 2.5)) : firingPoint;
        for (int sign : new int[]{flank, -flank, 0}) {
            double lateral = crest ? (tries == 0 ? .5 : 2.5) : flat(s.center.subtract(firingPoint)).length() < 5 ? 4 : 5;
            var to = p.add(right.scale(sign * lateral));
            if (!safe(m, to)) continue;
            leg(crest ? CREST : RETURN, to, now);
            flank = -flank;
            return true;
        }
        return false;
    }

    private boolean duel(long now, GroundModel m) {
        return !m.car() && GroundGuardRules.cannon(s.model) && threat.armored()
                && now - lastContact <= (move == COVER ? GroundGuardRules.CANNON_RELOAD : 12);
    }

    private GroundDriveIntent hold(long now, GroundState hull, GroundModel m) {
        if (!duel(now,m)) return GroundDriveIntent.STOP;
        Vec3 aim = threat.position();
        return pivot.hold(now,hull,hull.bearingTo(aim.x,aim.z),() -> roomToTurn(s,m,hull));
    }

    GroundDriveIntent drive(long now, GroundState hull, GroundModel m, boolean debug) {
        var tag = s.core.getPersistentData();
        if (debug || manualDriver || s.lastTick != now - 1 || s.gun == null || !s.gun.available()
                || GroundNavGoto.active(s.shipId) && !GroundNavGoto.frontOrder(s.shipId)
                || tag.hasUUID("SupportOwner") && !tag.hasUUID("FrontSpawn") && !tag.getBoolean("SupportAuto")) {
            if (autonomous) cancel();
            return null;
        }
        autonomous = true;
        if (now - lastCrew >= 5 || lastCrew == 0) {
            crew.update(s.level, s.sight, RULES, hull.x(), hull.y(), hull.z(), hull.yaw(), now);
            lastCrew = now;
        }
        if (routeAt >= now - 1) {
            // Do not brake an active routed column just because its platoon
            // assigned OVERWATCH or the gun reloaded. Keep the casualty stop.
            free();
            shot = false;
            if (!mobile()) return GroundDriveIntent.STOP;
            // An approach owner also sends heartbeats while explicitly parked for an armour duel.
            var pilot = GroundPilots.pilot(s.shipId);
            if (pilot!=null && pilot.holdingAt(now) && s.target!=null && threat!=null && duel(now,m)
                    && !GroundNavGoto.active(s.shipId)) return hold(now,hull,m);
            return null;
        }
        if (threat == null) return null;
        if (s.target == null || now - lastContact > 1 || move != FREE || shot || role != GroundBoundRole.DEFEND) {
            int memory = move == ADVANCE || screen ? 220 : GroundGuardRules.CANNON_RELOAD + 45;
            if (now - lastContact > memory || GroundIfvTargets.refresh(s.level, s.shipId, s.center,
                    GroundIfvTargets.FRONT_ARMOR_REACH, threat) == null) {
                if (GroundGuardCasualties.wreck(s.level, threat.shipId())) killed = now;
                threat = null;
                shot = false;
                free();
                return null;
            }
        }
        if (!mobile()) { free(); shot = false; return GroundDriveIntent.STOP; }
        if (now < cool) return null;
        if (move == FREE) axis = flat(threat.position().subtract(s.center)).normalize();
        if (role == GroundBoundRole.BOUND && move == FREE) {
            if (!advance(m, now)) { abort(now); return null; }
        }
        if (shot) {
            shot = false;
            if (move == FREE && now - firedAt <= 2 && role != GroundBoundRole.BOUND) cover(hull, m, now);
        }
        if ((move == FREE || move == SETTLE) && nextProbe == now && s.target != null) {
            blocks = 0;
            if (!shortMove(m, now, true)) { tries = GroundGuardRules.CREST_TRIES; abort(now); return null; }
            tries++;
        }
        if (move == FREE) {
            if (role == GroundBoundRole.OVERWATCH) return hold(now,hull,m);
            // Defenders may never need an advance leg. Only take over an idle hull with a live lock.
            if (s.target != null && duel(now,m) && !GroundNavGoto.active(s.shipId) && Math.abs(hull.speed()) < .45) return hold(now,hull,m);
            return null;
        }
        double left = hull.distTo(goal.x, goal.z);
        if (move == REVERSE) {
            double retreat = firingPoint.subtract(s.center).dot(axis);
            long elapsed = now - started;
            if (left < 1 || elapsed >= GroundGuardRules.REVERSE_TICKS && retreat >= 4) move = COVER;
            else if (elapsed >= GroundGuardRules.REVERSE_TICKS
                    && (retreat < 2.5 || now - progress > 12 || elapsed >= GroundGuardRules.REVERSE_TICKS + 20)) {
                abort(now);
                return null;
            }
        }
        if (move == COVER) {
            if (now < firedAt + GroundGuardRules.CANNON_RELOAD - GroundGuardRules.RETURN_TICKS) return hold(now,hull,m);
            if (!shortMove(m, now, false)) { abort(now); return null; }
            left = hull.distTo(goal.x, goal.z);
        }
        if (move == ADVANCE && left < 2) { move = SETTLE; started = now; }
        if (move == SETTLE) {
            if (now - started > 80) { abort(now); return null; }
            settled = now - started >= 6 && stable > 0 && now - stable >= 6 && s.target != null
                    && s.gun.hasSolution() && Math.abs(hull.speed()) < 1.5 && now - lastBlocked > 6;
            return hold(now,hull,m);
        }
        if (left < .85) { if (move == CREST) finishCrest(now); else free(); return GroundDriveIntent.STOP; }
        if (left < previous - .45) { previous = left; progress = now; }
        if (move == RETURN || move == CREST) {
            double heading = hull.bearingTo(goal.x,goal.z);
            double err = Math.abs(GroundState.wrap(heading-hull.yaw()));
            if (!Double.isFinite(lastAngle) || err < lastAngle-.08) { lastAngle=err; progress=now; }
        }
        if (now - progress >= (move == ADVANCE ? 85 : 50)
                || move != ADVANCE && now - started > (move == RETURN ? 135 : 95)
                || Math.abs(hull.roll()) > .45 || Math.abs(hull.pitch()) > .55
                || !clear(s, m, goal, Math.max(4, m.stopDistance(Math.abs(hull.speed())) + 3))) {
            abort(now);
            return null;
        }
        double speed = switch (move) {
            case REVERSE -> -RULES.reverseSpeed;
            case CREST -> 3.5;
            case RETURN -> RULES.moveFireSpeed;
            default -> GroundPlanner.engagementSpeed(RULES, left <= 18, s.target != null && !s.gun.loading()
                    && s.gun.hasSolution() && s.gun.aimError() <= 3);
        };
        double cap = speed < 0 ? m.maxReverse() : m.maxSpeed();
        return GroundDriveIntent.toPoint(goal.x, goal.z, Math.copySign(Math.min(cap, Math.abs(speed)), speed));
    }

    boolean clearLane() {
        var a = s.gun.muzzle();
        var b = s.target.position();
        return a != null && s.sight.rayClear(a.x,a.y,a.z,b.x,b.y,b.z)
                && !GroundIfvTargets.friendlyInLine(s.level, s.shipId, a, b, s.target);
    }

    String describe() {
        return role == GroundBoundRole.DEFEND && move == FREE ? "" : " " + role + "/" + move
                + (net == null ? "" : "/" + net.bounds.phase());
    }
}
