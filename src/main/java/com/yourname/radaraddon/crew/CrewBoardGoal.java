package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-P1 card 3.2-4: walk to the vehicle side, climb, sit. Works for any PathfinderMob with a {@link CrewOrder} - ours and, via
 * the TAOV bridge, TAOV crew NPCs. Two stages on purpose: vanilla pathfinding does not walk on VS ship blocks (they live in the
 * shipyard), so the walk ends at a standable point outside the vehicle's world box and the "climb" puts the mob on the seat.
 * All decisions come from {@link CrewBoardState}; this class only reads the world and carries them out. Top-level.
 */
public class CrewBoardGoal extends Goal {
    private final PathfinderMob mob;

    public CrewBoardGoal(PathfinderMob mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        return !mob.level().isClientSide && CrewOrders.has(mob.getUUID()) && !(mob.getVehicle() instanceof CrewSeatEntity);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(mob.level() instanceof ServerLevel level)) return;
        CrewOrder o = CrewOrders.get(mob.getUUID());
        if (o == null) return;
        long now = level.getGameTime();
        if (!o.dim.equals(level.dimension())) {
            CrewBoarding.end(level, mob, "crew.radaraddon.board_failed");
            return;
        }
        // CREW-P1c: reaction time / mounting order - stand still (at attention after "По местам!") until it is this man's turn
        if (o.holdUntil > 0 && (o.state == CrewBoardState.FORM_IN || o.state == CrewBoardState.WALK)) {
            if (now < o.holdUntil) {
                mob.getNavigation().stop();
                o.since = now;
                o.lastProgress = now;
                return;
            }
            o.holdUntil = 0;
            if (o.state == CrewBoardState.WALK) {
                if (mob instanceof CrewMember m && (m.routeAct() == CrewMoves.P_ATTENTION || m.routeAct() == CrewMoves.P_SALUTE)) m.setRouteAct(CrewMoves.P_NONE);
                CrewSeats.log("%s mount start seat %s", mob.getStringUUID(), o.seat.toShortString());
            }
        }
        // CREW-P1b: plan a hull route once (getting in); none -> the P1 way (walk beside the vehicle, climb = sit directly)
        CrewRouteRun run = CrewRoutes.get(mob.getUUID());
        if (!o.exit && o.state == CrewBoardState.WALK && run == null && !o.noRoute && now >= o.nextRoute) {
            CrewRoutes.Plan p = CrewRoutes.plan(level, mob, o.seat, false, null);
            if (p.run() != null) run = p.run();
            else if (p.retry()) o.nextRoute = now + 1;
            else {
                o.noRoute = true;
                CrewSeats.log("%s seat %s: no hull route (%s), the P1 way", mob.getStringUUID(), o.seat.toShortString(), p.why());
            }
        }
        Vec3 me = CrewSeats.worldPos(mob);
        boolean atStation = false;
        if (o.state == CrewBoardState.WALK && run != null) {
            o.approach = CrewRoutes.stationWorld(level, run);
            o.approachFound = o.approach != null;
            // code review C1: somebody else is going up this way -> wait at the queue point 1.5 m out, not on the station
            boolean taken = CrewRoutes.entryTaken(run);
            CrewRoutes.setQueued(run, taken, now);
            if (taken && o.approach != null) o.approach = queuePoint(level, run, o.approach);
            if (o.approach != null && me != null && !taken)
                atStation = Math.hypot(o.approach.x - me.x, o.approach.z - me.z) <= 0.8 && Math.abs(o.approach.y - me.y) <= 1.2;
        } else if (o.state == CrewBoardState.WALK && now >= o.nextApproach) {
            o.approach = CrewBoarding.approach(level, o);
            o.approachFound = o.approach != null;
            o.nextApproach = now + 20;
        }
        // CREW-P1b 3.6: the line in front of the vehicle ("К машине!" before mounting, after getting out)
        boolean inForm = o.state == CrewBoardState.FORM_IN || o.state == CrewBoardState.FORM_OUT;
        boolean atSlot = false, groupReady = false;
        if (inForm) {
            Vec3 slot = CrewDrills.slot(level, o.seat, o.formK, o.formN);
            o.approach = slot;
            o.approachFound = slot != null;
            if (slot == null || me == null) atSlot = true;
            else {
                atSlot = Math.hypot(slot.x - me.x, slot.z - me.z) <= CrewRules.FORM_ARRIVE && Math.abs(slot.y - me.y) <= 1.5;
                double d = me.distanceTo(slot);
                if (!o.formArrived && d < o.best - 0.5) {
                    o.best = d;
                    o.lastProgress = now;
                }
            }
            if (atSlot && !o.formArrived) {
                o.formArrived = true;
                o.lastProgress = now;                                 // the hold counts from here
            }
            if (o.state == CrewBoardState.FORM_IN) groupReady = CrewDrills.groupReady(level, o.seat);
        }
        Vec3 seatW = CrewSeats.blockWorld(level, o.seat);
        double horiz = Double.NaN, height = Double.NaN;
        if (me != null && o.approach != null) {
            double dx = o.approach.x - me.x, dz = o.approach.z - me.z;
            horiz = Math.sqrt(dx * dx + dz * dz);
            height = o.approach.y - me.y;
            // R10: progress = getting nearer the station / approach point
            double d = me.distanceTo(o.approach);
            // close to the station but jostled by the crew beside it: not stuck (the walk timeout still applies)
            if (o.state == CrewBoardState.WALK && run != null && !run.queued() && horiz < 2.0) o.lastProgress = now;
            if (o.state == CrewBoardState.WALK && d < o.best - 0.5) {
                o.best = d;
                o.lastProgress = now;
                o.since = now;
            }
        }
        double toSeat = me != null && seatW != null ? me.distanceTo(seatW) : Double.NaN;
        CrewSeatEntity se = CrewSeats.seatEntityAt(level, o.seat);
        boolean seatFree = CrewBoarding.seatLoaded(level, o.seat) && (se == null || se.getPassengers().isEmpty());
        // code review 8g: loaded / ownerOnShip are real (they were fixed true / false); an unloaded seat releases the order now
        // instead of waiting for the reservation to run out
        ServerPlayer owner = ownerPlayer(level);
        boolean onRoute = o.state == CrewBoardState.ROUTE || o.state == CrewBoardState.EXIT;
        if (onRoute) o.since = now;                                   // a live run is never purged; its own stuck rule ends it
        boolean mine = o.exit || CrewBoarding.reservationMine(level, o, mob.getUUID());
        if (run != null) o.onHull = run.onHull();
        else if (!onRoute) o.onHull = false;
        CrewBoardIn in = new CrewBoardIn(now, o.since, horiz, height, toSeat, CrewBoarding.vehicleSpeed(level, o.seat),
                mine, ownerOk(level), owner != null && CrewFollowGoal.onShip(owner),
                o.exit || CrewBoarding.seatLoaded(level, o.seat), mob.isAlive(), o.approachFound, seatFree,
                onRoute && run != null ? run.lastProgress() : o.lastProgress,
                run != null && run.queued() && CrewRules.queueHolds(now, run.queueSince),   // C1: a bounded wait
                Math.max(o.replans, run == null ? 0 : run.replans),
                onRoute ? run != null : run != null && atStation, o.onHull, run != null && run.atGoal(),
                run != null, atSlot, groupReady);
        int before = o.state;
        CrewBoardOut out = CrewBoardState.step(o.state, in);
        if (out.restartClock()) o.since = now;
        // R6: a reservation that is making progress is renewed
        if (!o.exit && (before == CrewBoardState.WALK || before == CrewBoardState.ROUTE || before == CrewBoardState.FORM_IN)
                && CrewRules.renewDue(now, o.lastRenew) && mine) {
            CrewSeatBlockEntity be = CrewSeats.seatBe(level, o.seat);
            if (be != null) be.reserve(mob.getUUID(), now + CrewRules.RESERVATION_TICKS);
            o.lastRenew = now;
        }
        switch (out.action()) {
            case CrewBoardState.A_MOVE -> {
                // every tick: the straight last metres steer by MoveControl, which stops unless re-aimed each tick (container
                // regression 11-17: re-aimed every 10 t, a crew member crept at a tenth of its speed); paths re-planned every 10 t
                if (o.approach != null) {
                    boolean repath = now >= o.nextPath;
                    if (mob instanceof CrewMember m && (m.routeAct() == CrewMoves.P_ATTENTION || m.routeAct() == CrewMoves.P_SALUTE)) m.setRouteAct(CrewMoves.P_NONE);
                    moveTowards(level, o, run, me, repath);
                    if (repath) o.nextPath = now + 10;
                }
            }
            case CrewBoardState.A_WAIT_STOP, CrewBoardState.A_WAIT -> mob.getNavigation().stop();
            case CrewBoardState.A_START_ROUTE -> {
                mob.getNavigation().stop();
                if (run != null) {
                    run.started = true;
                    run.lastProgress = now;
                }
                CrewSeats.log("%s at the station for seat %s: on the hull route", mob.getStringUUID(), o.seat.toShortString());
            }
            case CrewBoardState.A_REPLAN -> {
                if (onRoute && run != null) {
                    CrewRoutes.Plan p = CrewRoutes.replan(level, mob, run);
                    CrewSeats.log("%s re-plan %s: %s", mob.getStringUUID(), o.exit ? "out" : "in", p.run() != null ? "ok" : p.why());
                } else {
                    o.replans++;
                    o.lastProgress = now;
                    o.best = Double.POSITIVE_INFINITY;
                    o.nextPath = 0;
                    if (run != null) {
                        CrewRoutes.abort(level, mob, "re-plan on the way");
                        o.nextRoute = now;
                    }
                    CrewSeats.log("%s stuck on the way to seat %s: re-plan", mob.getStringUUID(), o.seat.toShortString());
                }
            }
            case CrewBoardState.A_FALLBACK -> {
                CrewRoutes.abort(level, mob, out.state() == CrewBoardState.CLIMB ? "route lost on the vehicle, boarding from here" : "route lost, the P1 way");
                o.noRoute = true;
            }
            case CrewBoardState.A_SIT -> {
                mob.getNavigation().stop();
                // sit first, then end the run: a seated rider no longer counts as standing in the hatch, so it closes behind
                boolean sat = CrewFleet.qualified(level,o.seat,mob) && CrewSeats.sit(level, o.seat, mob);
                CrewRoutes.abort(level, mob, sat ? "seated" : "seat taken");
                if (sat) CrewDrills.seated(level, o.seat, mob.getUUID());       // P1c: the last one -> "crew ready"

                CrewBoarding.end(level, mob, sat ? null : "crew.radaraddon.board_taken");
                if (mob instanceof CrewMember m) m.setCrewState(CrewBoardState.FOLLOW);
                return;
            }
            case CrewBoardState.A_EXIT_DONE -> {
                CrewRoutes.abort(level, mob, "out of the vehicle");
                // 3.6: line up in front of the vehicle (if it has a front), then done
                if (o.formN > 0 && CrewDrills.slot(level, o.seat, o.formK, o.formN) != null) {
                    o.state = CrewBoardState.FORM_OUT;
                    o.since = now;
                    o.lastProgress = now;
                    o.best = Double.POSITIVE_INFINITY;
                    o.formArrived = false;
                    return;
                }
                CrewBoarding.end(level, mob, null);
                return;
            }
            case CrewBoardState.A_ATTENTION -> {
                mob.getNavigation().stop();
                // P1c: face the player who gave the order (the vehicle's front when he is not here); salute him when he is close
                float yaw = CrewDrills.facing(level, o, me);
                mob.setYRot(yaw);
                mob.setYBodyRot(yaw);
                mob.setYHeadRot(yaw);
                if (mob instanceof CrewMember m) m.setRouteAct(CrewDrills.salute(level, o, me) ? CrewMoves.P_SALUTE : CrewMoves.P_ATTENTION);
                if (before == CrewBoardState.FORM_IN) CrewDrills.arrived(level, o.seat, mob.getUUID());
                else if (before == CrewBoardState.FORM_OUT) CrewDrills.arrivedOut(level, o.seat, mob.getUUID());
            }
            case CrewBoardState.A_FORM_DONE -> {
                if (mob instanceof CrewMember m) m.setRouteAct(CrewMoves.P_NONE);
                CrewBoarding.end(level, mob, null);
                return;
            }
            case CrewBoardState.A_EXIT_FALLBACK -> {
                CrewRoutes.abort(level, mob, "leaving the P1 way");
                CrewBoarding.landBeside(level, mob, o.seat);
                CrewBoarding.end(level, mob, null);
                return;
            }
            case CrewBoardState.A_RELEASE -> CrewBoarding.end(level, mob, null);
            case CrewBoardState.A_GIVE_UP_FAR -> CrewBoarding.end(level, mob, "crew.radaraddon.board_far");
            case CrewBoardState.A_GIVE_UP_NO_SPOT -> CrewBoarding.end(level, mob, "crew.radaraddon.board_no_spot");
            case CrewBoardState.A_GIVE_UP_TAKEN -> CrewBoarding.end(level, mob, "crew.radaraddon.board_taken");
            default -> { }
        }
        if (out.state() == CrewBoardState.CLIMB && before != CrewBoardState.CLIMB) {
            CrewRoutes.abort(level, mob, "boarding directly");
            CrewSeats.log("%s at the vehicle side for seat %s: %s", mob.getStringUUID(), o.seat.toShortString(),
                    before == CrewBoardState.ROUTE ? "boarding directly (stuck on the hull route, seat within reach)"
                            : !o.approachFound ? "boarding directly (no footing beside the vehicle, seat within reach)"
                            : horiz <= CrewRules.ARRIVE_HORIZONTAL ? "walked there" : "boarding directly (walk timed out or stuck, seat within reach)");
        }
        if (out.state() == CrewBoardState.CLIMB) mob.getNavigation().stop();
        if (before == CrewBoardState.FORM_IN && out.state() == CrewBoardState.WALK) {      // "По местам!"
            o.best = Double.POSITIVE_INFINITY;
            o.lastProgress = now;
            o.nextRoute = now;
            o.formArrived = false;
            // P1c: one after another (driver first, commander last): stand at attention until this man's turn
            o.holdUntil = now + Math.max(1, o.mountDelay);
            CrewSeats.log("%s: po mestam - mounting seat %s in %d t", mob.getStringUUID(), o.seat.toShortString(), o.mountDelay);
        }
        o.state = out.state() == CrewBoardState.SEATED ? o.state : out.state();
        if ((o.state == CrewBoardState.WALK || o.state == CrewBoardState.FORM_IN || o.state == CrewBoardState.FORM_OUT) && o.approach != null
                && !(out.action() == CrewBoardState.A_ATTENTION)) mob.getLookControl().setLookAt(o.approach.x, o.approach.y + 1, o.approach.z);
    }

    /**
     * The world leg. To a station (CREW-P1b, R10 / K2 of PA-1): around the hull by its widened box's corners with vanilla
     * pathfinding, then the last few metres straight (vanilla pathfinding does not reach a cell right next to a VS hull,
     * TK-019); without a route: P1's walk to the approach point.
     */
    private void moveTowards(ServerLevel level, CrewOrder o, @Nullable CrewRouteRun run, @Nullable Vec3 me, boolean repath) {
        Vec3 goal = o.approach;
        boolean drill = o.state == CrewBoardState.FORM_IN || o.state == CrewBoardState.FORM_OUT;
        double speed = (run != null || drill ? CrewRules.RUN_SPEED : 1.0) * CrewRules.personalSpeed(CrewRoutes.bits(mob));   // P1c
        Object hull = drill ? com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, o.seat) : null;
        net.minecraft.world.phys.AABB box = null;
        if ((run != null || hull != null) && me != null) {
            box = run != null ? CrewRoutes.shipBox(level, run) : com.yourname.radaraddon.vs2.VsPhysics.worldBounds(hull);
            // the body is 0.6 wide: a line that grazes the hull still rubs along it (container truck run 11-17) -> test against the
            // box grown by half a body; the stations (cell centres 0.5 off the hull face) stay outside it
            if (box != null) box = box.inflate(0.3, 0, 0.3);
            if (box != null && box.contains(goal.x, box.minY + 0.1, goal.z)) box = null;
            if (box != null) {
                double[][] way = com.yourname.radaraddon.hullwalk.HullDetour.around(new double[]{box.minX, box.minY, box.minZ},
                        new double[]{box.maxX, box.maxY, box.maxZ}, com.yourname.radaraddon.para.ParaRules.DETOUR_MARGIN,
                        new double[]{me.x, me.y, me.z}, new double[]{goal.x, goal.y, goal.z});
                // the first corner not already reached (standing on a corner, it is the first way point again)
                for (double[] w : way) {
                    if (Math.hypot(w[0] - me.x, w[1] - me.z) <= 1.0) continue;
                    Vec3 corner = CrewSeats.stand(level, w[0], box.minY, w[1]);
                    if (corner != null) goal = corner;
                    break;
                }
            }
            // near the hull: steer straight (each leg to a corner / the target is clear of the hull by construction; vanilla
            // pathfinding beside a VS hull is unreliable - TK-019; container drill run 11-17: a crew member stood against the
            // hull with a path "in progress"); far: vanilla paths for the terrain
            double nearHull = box == null ? Double.POSITIVE_INFINITY
                    : Math.hypot(Math.max(0, Math.max(box.minX - me.x, me.x - box.maxX)), Math.max(0, Math.max(box.minZ - me.z, me.z - box.maxZ)));
            if (nearHull < 12 || goal == o.approach && Math.hypot(goal.x - me.x, goal.z - me.z) < 5) {
                mob.getNavigation().stop();
                mob.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, speed);
                return;
            }
        }
        if (!repath) return;
        // accuracy 0: walk onto the target block itself. moveTo(x, y, z) paths to within 1 block, which can stop ~1.5 m off an
        // approach point on a block edge (container demo 11-17: 2/3 seated after 10 s, the third 1.49-1.52 m away).
        Path path = mob.getNavigation().createPath(BlockPos.containing(goal), 0);
        if (path != null) mob.getNavigation().moveTo(path, speed);
    }

    /** C1: {@link CrewRules#QUEUE_BACK} out from the station, away from the hull (standable ground), or the station itself. */
    private static Vec3 queuePoint(ServerLevel level, CrewRouteRun run, Vec3 station) {
        net.minecraft.world.phys.AABB box = CrewRoutes.shipBox(level, run);
        if (box == null) return station;
        Vec3 c = box.getCenter();
        Vec3 out = new Vec3(station.x - c.x, 0, station.z - c.z);
        if (out.lengthSqr() < 1e-6) return station;
        Vec3 q = station.add(out.normalize().scale(CrewRules.QUEUE_BACK));
        Vec3 g = CrewSeats.stand(level, q.x, station.y, q.z);
        return g != null && Math.abs(g.y - station.y) <= 1.1 ? g : station;
    }

    /** Ours: the owner is online, in this dimension and alive. TAOV crew: no owner (TAOV has none) -> always true. */
    private boolean ownerOk(ServerLevel level) {
        if (!(mob instanceof CrewMember m) || m.owner() == null) return true;
        return ownerPlayer(level) != null;
    }

    @org.jetbrains.annotations.Nullable
    private ServerPlayer ownerPlayer(ServerLevel level) {
        if (!(mob instanceof CrewMember m) || m.owner() == null) return null;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(m.owner());
        return p != null && p.isAlive() && p.level() == level ? p : null;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        if (mob.level() instanceof ServerLevel level) CrewRoutes.abort(level, mob, "goal stopped");   // R8
    }
}
