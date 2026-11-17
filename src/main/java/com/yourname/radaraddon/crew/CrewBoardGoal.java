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
            if (o.approach != null && me != null)
                atStation = Math.hypot(o.approach.x - me.x, o.approach.z - me.z) <= 0.8 && Math.abs(o.approach.y - me.y) <= 1.2;
        } else if (o.state == CrewBoardState.WALK && now >= o.nextApproach) {
            o.approach = CrewBoarding.approach(level, o);
            o.approachFound = o.approach != null;
            o.nextApproach = now + 20;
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
            if (o.state == CrewBoardState.WALK && run != null && horiz < 2.0) o.lastProgress = now;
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
        CrewBoardIn in = new CrewBoardIn(now, o.since, horiz, height, toSeat, CrewBoarding.vehicleSpeed(level, o.seat),
                mine, ownerOk(level), owner != null && CrewFollowGoal.onShip(owner),
                o.exit || CrewBoarding.seatLoaded(level, o.seat), mob.isAlive(), o.approachFound, seatFree,
                onRoute && run != null ? run.lastProgress() : o.lastProgress, run != null && run.queued(),
                Math.max(o.replans, run == null ? 0 : run.replans),
                onRoute ? run != null : run != null && atStation, run != null && run.onHull(), run != null && run.atGoal(),
                run != null);
        int before = o.state;
        CrewBoardOut out = CrewBoardState.step(o.state, in);
        if (out.restartClock()) o.since = now;
        // R6: a reservation that is making progress is renewed
        if (!o.exit && (before == CrewBoardState.WALK || before == CrewBoardState.ROUTE) && CrewRules.renewDue(now, o.lastRenew) && mine) {
            CrewSeatBlockEntity be = CrewSeats.seatBe(level, o.seat);
            if (be != null) be.reserve(mob.getUUID(), now + CrewRules.RESERVATION_TICKS);
            o.lastRenew = now;
        }
        switch (out.action()) {
            case CrewBoardState.A_MOVE -> {
                if (now >= o.nextPath && o.approach != null) {
                    moveTowards(level, o, run, me);
                    o.nextPath = now + 10;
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
                CrewRoutes.abort(level, mob, "route lost, the P1 way");
                o.noRoute = true;
            }
            case CrewBoardState.A_SIT -> {
                mob.getNavigation().stop();
                // sit first, then end the run: a seated rider no longer counts as standing in the hatch, so it closes behind
                boolean sat = CrewSeats.sit(level, o.seat, mob);
                CrewRoutes.abort(level, mob, sat ? "seated" : "seat taken");
                CrewBoarding.end(level, mob, sat ? null : "crew.radaraddon.board_taken");
                if (mob instanceof CrewMember m) m.setCrewState(CrewBoardState.FOLLOW);
                return;
            }
            case CrewBoardState.A_EXIT_DONE -> {
                CrewRoutes.abort(level, mob, "out of the vehicle");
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
                            : horiz <= CrewRules.ARRIVE_HORIZONTAL ? "walked there" : "boarding directly (walk timed out, seat within reach)");
        }
        if (out.state() == CrewBoardState.CLIMB) mob.getNavigation().stop();
        o.state = out.state() == CrewBoardState.SEATED ? o.state : out.state();
        if (o.state == CrewBoardState.WALK && o.approach != null) mob.getLookControl().setLookAt(o.approach.x, o.approach.y + 1, o.approach.z);
    }

    /**
     * The world leg. To a station (CREW-P1b, R10 / K2 of PA-1): around the hull by its widened box's corners with vanilla
     * pathfinding, then the last few metres straight (vanilla pathfinding does not reach a cell right next to a VS hull,
     * TK-019); without a route: P1's walk to the approach point.
     */
    private void moveTowards(ServerLevel level, CrewOrder o, @Nullable CrewRouteRun run, @Nullable Vec3 me) {
        Vec3 goal = o.approach;
        if (run != null && me != null) {
            net.minecraft.world.phys.AABB box = CrewRoutes.shipBox(level, run);
            if (box != null) {
                double[][] way = com.yourname.radaraddon.hullwalk.HullDetour.around(new double[]{box.minX, box.minY, box.minZ},
                        new double[]{box.maxX, box.maxY, box.maxZ}, com.yourname.radaraddon.para.ParaRules.DETOUR_MARGIN,
                        new double[]{me.x, me.y, me.z}, new double[]{goal.x, goal.y, goal.z});
                if (way.length > 0) {
                    Vec3 corner = CrewSeats.stand(level, way[0][0], box.minY, way[0][1]);
                    if (corner != null) goal = corner;
                }
            }
            if (goal == o.approach && Math.hypot(goal.x - me.x, goal.z - me.z) < 5) {
                mob.getNavigation().stop();
                mob.getMoveControl().setWantedPosition(goal.x, goal.y, goal.z, 1.0);
                return;
            }
        }
        // accuracy 0: walk onto the target block itself. moveTo(x, y, z) paths to within 1 block, which can stop ~1.5 m off an
        // approach point on a block edge (container demo 11-17: 2/3 seated after 10 s, the third 1.49-1.52 m away).
        Path path = mob.getNavigation().createPath(BlockPos.containing(goal), 0);
        if (path != null) mob.getNavigation().moveTo(path, 1.0);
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
