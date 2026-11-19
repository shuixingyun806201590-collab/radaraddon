package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.hullwalk.ShipCells;
import com.yourname.radaraddon.hullwalk.ShipEntries;
import com.yourname.radaraddon.hullwalk.ShipRoute;
import com.yourname.radaraddon.hullwalk.ShipRouteOptions;
import com.yourname.radaraddon.hullwalk.ShipRouteStep;
import com.yourname.radaraddon.hullwalk.HullDoors;
import com.yourname.radaraddon.hullwalk.HullLocks;
import com.yourname.radaraddon.hullwalk.mc.HullDoorOps;
import com.yourname.radaraddon.hullwalk.mc.HullDrag;
import com.yourname.radaraddon.hullwalk.mc.HullSnapshot;
import com.yourname.radaraddon.hullwalk.mc.HullUp;
import com.yourname.radaraddon.para.ParaRules;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P1b (card 3.2, R2 / R3 / R7 / R8 / R9 / R11 / R12 / R13): crew members getting in and out of a vehicle along a hull route,
 * like a player: walk / jump (1 cell) / climb (2-3 cells, climbing animation) / drop / through wooden hatches and doors, which
 * they open, and the last one through closes again (if they were closed). Plans with the shared {@code hullwalk} classes on one
 * snapshot per ship (loaded blocks only, size-capped, at most {@link ParaRules#ROUTES_PER_TICK} searches per tick of at most
 * {@link ParaRules#ROUTE_NODES} nodes), moves everybody at server tick END with the ship's current transform (TK-019 invariant 2),
 * one person at a time through each entry / door / hatch (R3). Every way a run ends goes through {@link #abort} (R8). Server
 * thread only; memory only. Top-level.
 */
public final class CrewRoutes {
    private CrewRoutes() {}

    static final long SNAP_TTL = 600;

    static final class ShipState {
        HullSnapshot snap;
        long at;
        final HullDoors doors = new HullDoors();
        final Map<Long, UUID> locks = new HashMap<>();
    }

    private static final Map<Long, ShipState> SHIPS = new HashMap<>();
    private static final Map<UUID, CrewRouteRun> RUNS = new LinkedHashMap<>();
    private static final Map<UUID, ResourceKey<Level>> DIMS = new HashMap<>();
    private static final Set<Long> GONE = Collections.synchronizedSet(new HashSet<>());
    private static int budget;
    /** Code review C4: crew still seated whose leaving route waits for next tick's search budget (seat, dimension). */
    private static final Map<UUID, Object[]> DEFERRED = new LinkedHashMap<>();

    static void deferExit(UUID crew, ResourceKey<Level> dim, BlockPos seat) {
        DEFERRED.put(crew, new Object[]{dim, seat.immutable()});
    }

    @Nullable
    public static CrewRouteRun get(UUID crew) {
        return crew == null ? null : RUNS.get(crew);
    }

    public static int size() {
        return RUNS.size();
    }

    // ------------------------------------------------------------------ planning

    /** Result of {@link #plan}: a run, or why there is none; {@code retry}: no budget this tick, ask again. */
    record Plan(@Nullable CrewRouteRun run, String why, boolean retry) {}

    static Plan plan(ServerLevel level, PathfinderMob mob, BlockPos seat, boolean exit, @Nullable int[] from) {
        if (budget >= ParaRules.ROUTES_PER_TICK) return new Plan(null, "search budget", true);
        budget++;
        Object ship = VsPhysics.shipAt(level, seat);
        if (ship == null) return new Plan(null, "ground seat (no hull)", false);
        double tilt = HullUp.tiltDeg(ship);
        if (!(tilt <= CrewRules.ROUTE_MAX_TILT_DEG)) return new Plan(null, String.format(java.util.Locale.ROOT, "vehicle tilted %.0f deg", tilt), false);
        long id = VsPhysics.shipId(ship);
        long now = level.getGameTime();
        ShipState st = state(level, ship, id, now, from != null);
        if (st == null) return new Plan(null, "hull snapshot unavailable (unloaded or too big)", false);
        ShipCells c = st.snap.cells;
        BlockPos o = st.snap.origin;
        int[] seatL = {seat.getX() - o.getX(), seat.getY() - o.getY(), seat.getZ() - o.getZ()};
        List<int[]> stations = new ArrayList<>();
        for (int[] s : ShipEntries.boardingPoints(c, c.minY(), ShipRouteOptions.CREW)) {
            Vec3 w = world(ship, st.snap, s[0] + 0.5, s[1], s[2] + 0.5);
            if (w == null || !CrewRules.inWorld(w.x, w.z)) continue;
            Vec3 g = CrewSeats.stand(level, w.x, w.y, w.z);
            if (g != null && Math.abs(g.y - w.y) <= 1.1) stations.add(s);
        }
        if (stations.isEmpty() && from == null) return new Plan(null, "no ground beside the vehicle", false);
        List<ShipRouteStep> r;
        if (from != null) {
            List<int[]> s = new ArrayList<>();
            s.add(from);
            r = ShipRoute.search(c, s, null, exit ? stations : ShipRoute.seatGoal(seatL), ParaRules.ROUTE_NODES, ShipRouteOptions.CREW);
        } else if (!exit) {
            Vec3 me = CrewSeats.worldPos(mob);
            double[] cost = new double[stations.size()];
            // spread out: a station next to one somebody else is heading for costs more (no jostling at the hull side)
            List<int[]> taken = new ArrayList<>();
            for (CrewRouteRun other : RUNS.values()) if (other.shipId == id && !other.exit) taken.add(new int[]{other.route.get(0).x, other.route.get(0).z});
            for (int i = 0; i < cost.length; i++) {
                int[] s = stations.get(i);
                Vec3 w = world(ship, st.snap, s[0] + 0.5, s[1], s[2] + 0.5);
                cost[i] = me == null || w == null ? 0 : 0.5 * me.distanceTo(w);
                for (int[] tk : taken) if (Math.abs(tk[0] - s[0]) <= 1 && Math.abs(tk[1] - s[2]) <= 1) cost[i] += 4;
            }
            r = ShipRoute.search(c, stations, cost, ShipRoute.seatGoal(seatL), ParaRules.ROUTE_NODES, ShipRouteOptions.CREW);
        } else {
            List<int[]> s = new ArrayList<>();
            s.add(seatL);
            r = ShipRoute.search(c, s, null, stations, ParaRules.ROUTE_NODES, ShipRouteOptions.CREW);
        }
        if (r == null || r.size() < 2) return new Plan(null, "no way in on the hull", false);
        Map<Integer, long[]> doors = new HashMap<>();
        for (int k = 1; k < r.size(); k++) {
            long[] d = doorCells(c, r.get(k - 1), r.get(k));
            if (d.length > 0) doors.put(k, d);
        }
        CrewRouteRun run = new CrewRouteRun(mob.getUUID(), id, st.snap, r, exit, seat, doors, now);
        run.locks = HullLocks.locks(c, r, exit);
        for (long[] d : doors.values()) for (long k : d) st.doors.willPass(mob.getStringUUID(), k);
        RUNS.put(mob.getUUID(), run);
        DIMS.put(mob.getUUID(), level.dimension());
        CrewSeats.log("%s route %s seat %s: %s", mob.getStringUUID(), exit ? "out from" : "in to", seat.toShortString(), r);
        return new Plan(run, "ok", false);
    }

    /** Re-plan from where the run stands now (R10 / K6: something moved into the way). */
    static Plan replan(ServerLevel level, PathfinderMob mob, CrewRouteRun old) {
        if (budget >= ParaRules.ROUTES_PER_TICK) return new Plan(null, "search budget", true);
        ShipRouteStep at = old.current();
        int replans = old.replans + 1;
        abort(level, mob, "re-plan", false);
        Plan p = plan(level, mob, old.seat, old.exit, new int[]{at.x, at.y, at.z});
        if (p.run() != null) {
            p.run().replans = replans;
            p.run().started = true;
        }
        return p;
    }

    @Nullable
    static ShipState state(ServerLevel level, Object ship, long id, long now, boolean fresh) {
        ShipState st = SHIPS.get(id);
        // code review C7: a re-plan re-reads the hull at most once per ship and tick
        if (st == null || fresh && st.at != now || now - st.at > SNAP_TTL) {
            HullSnapshot snap = HullSnapshot.take(level, ship, true);   // CREW-P1c: crews open their iron hatches too
            if (snap == null) return null;
            if (st == null) {
                st = new ShipState();
                SHIPS.put(id, st);
            }
            st.snap = snap;
            st.at = now;
        }
        return st;
    }

    /** Door / hatch cells a move passes (pure: {@link HullLocks#doorCells}). */
    static long[] doorCells(ShipCells c, ShipRouteStep a, ShipRouteStep b) {
        return HullLocks.doorCells(c, a, b);
    }

    /** C1: somebody else holds the entry of this run (its first cell on the hull): wait at the queue point, not on the station. */
    static boolean entryTaken(CrewRouteRun run) {
        ShipState st = SHIPS.get(run.shipId);
        long[] w = run.locks.get(1);
        if (st == null || w == null) return false;
        for (long k : w) {
            UUID h = st.locks.get(k);
            if (h != null && !h.equals(run.crew)) {
                if (!run.queued) CrewSeats.log("%s waits at the queue point beside the station for %s", run.crew, h);
                return true;
            }
        }
        return false;
    }

    /** C1: start / stop waiting (the boarding goal and {@link #step} share it). */
    static void setQueued(CrewRouteRun r, boolean q, long now) {
        if (q && r.queueSince < 0) r.queueSince = now;
        if (!q && r.queued) r.lastProgress = now;            // the wait does not count as being stuck afterwards
        if (!q) r.queueSince = -1;
        r.queued = q;
    }

    // ------------------------------------------------------------------ positions

    @Nullable
    static Vec3 world(Object ship, HullSnapshot snap, double lx, double ly, double lz) {
        return VsPhysics.pointToWorld(ship, new Vec3(snap.origin.getX() + lx, snap.origin.getY() + ly, snap.origin.getZ() + lz), false);
    }

    @Nullable
    static double[] local(Object ship, HullSnapshot snap, Vec3 w) {
        Vec3 y = VsPhysics.pointToLocal(ship, w, false);
        return y == null ? null : new double[]{y.x - snap.origin.getX(), y.y - snap.origin.getY(), y.z - snap.origin.getZ()};
    }

    /** World point of the run's first cell (the station, getting in); null when the ship is gone. */
    @Nullable
    static Vec3 stationWorld(ServerLevel level, CrewRouteRun run) {
        Object ship = VsPhysics.loadedShipById(level, run.shipId);
        ShipRouteStep s = run.route.get(0);
        return ship == null ? null : world(ship, run.snap, s.x + 0.5, s.y, s.z + 0.5);
    }

    @Nullable
    static AABB shipBox(ServerLevel level, CrewRouteRun run) {
        Object ship = VsPhysics.loadedShipById(level, run.shipId);
        return ship == null ? null : VsPhysics.worldBounds(ship);
    }

    // ------------------------------------------------------------------ moving (server tick END)

    public static void tickEnd(MinecraftServer server) {
        budget = 0;
        if (!DEFERRED.isEmpty()) leaveDeferred(server);
        if (!GONE.isEmpty()) {
            Set<Long> gone;
            synchronized (GONE) {
                gone = new HashSet<>(GONE);
                GONE.clear();
            }
            for (CrewRouteRun r : new ArrayList<>(RUNS.values())) if (gone.contains(r.shipId)) {
                ServerLevel l = server.getLevel(DIMS.get(r.crew));
                Entity e = l == null ? null : l.getEntity(r.crew);
                if (e instanceof PathfinderMob m) abort(l, m, "ship gone");
                else drop(r, l);
            }
            for (long id : gone) {
                SHIPS.remove(id);
                CrewDrills.shipGone(id);                         // code review C8: no drill kept for a deleted ship
            }
        }
        for (CrewRouteRun r : new ArrayList<>(RUNS.values())) {
            ServerLevel level = server.getLevel(DIMS.get(r.crew));
            Entity e = level == null ? null : level.getEntity(r.crew);
            if (!(e instanceof PathfinderMob mob) || !mob.isAlive() || mob.isRemoved()) {
                drop(r, level);
                continue;
            }
            Object ship = VsPhysics.loadedShipById(level, r.shipId);
            if (ship == null) {
                abort(level, mob, "ship not loaded");
                continue;
            }
            if (!r.started || r.atGoal) continue;
            step(level, mob, r, ship);
        }
        long now = server.overworld().getGameTime();
        // R7: doors passed while somebody stood in them close once they are free
        if (now % 20 == 0) for (Map.Entry<Long, ShipState> en : SHIPS.entrySet()) {
            ShipState st = en.getValue();
            if (st.doors.isEmpty() || st.snap == null) continue;
            for (ServerLevel l : server.getAllLevels()) {
                Object ship = VsPhysics.loadedShipById(l, en.getKey());
                if (ship == null) continue;
                for (long d : st.doors.sweep(k -> occupied(l, ship, st.snap, k))) closeDoor(l, st.snap, d);
                break;
            }
        }
        SHIPS.entrySet().removeIf(en -> now - en.getValue().at > SNAP_TTL && RUNS.values().stream().noneMatch(r -> r.shipId == en.getKey()));
    }

    /** C4: plan the leaving routes that had no search budget; still none -> next tick; no route at all -> the P1 way. */
    @SuppressWarnings("unchecked")
    private static void leaveDeferred(MinecraftServer server) {
        for (Map.Entry<UUID, Object[]> en : new ArrayList<>(DEFERRED.entrySet())) {
            ServerLevel l = server.getLevel((ResourceKey<Level>) en.getValue()[0]);
            BlockPos seat = (BlockPos) en.getValue()[1];
            Entity e = l == null ? null : l.getEntity(en.getKey());
            CrewOrder o = CrewOrders.get(en.getKey());
            if (!(e instanceof CrewMember m) || o == null || !o.exit || !(m.getVehicle() instanceof CrewSeatEntity se)) {
                DEFERRED.remove(en.getKey());
                continue;
            }
            Plan p = plan(l, m, seat, true, null);
            if (p.run() == null && p.retry()) continue;
            DEFERRED.remove(en.getKey());
            if (p.run() != null && CrewBoarding.standUp(l, m, seat, p.run())) continue;
            CrewSeats.log("%s leaving seat %s (deferred): no hull route (%s), the P1 way", m.getStringUUID(), seat.toShortString(), p.why());
            CrewBoarding.end(l, m, null);
            CrewSeats.standOne(l, se, m);
        }
    }

    static void step(ServerLevel level, PathfinderMob mob, CrewRouteRun r, Object ship) {
        long now = level.getGameTime();
        ShipState st = SHIPS.get(r.shipId);
        if (st == null) {
            r.blocked = true;
            return;
        }
        if (r.i >= r.route.size()) {
            r.atGoal = true;
            return;
        }
        ShipRouteStep a = r.route.get(r.i - 1), b = r.route.get(r.i);
        boolean last = r.i == r.route.size() - 1;
        // code review C3 (TK-019 #3): not onto a vehicle that drives off - wait at the station until it stands
        if (!r.exit && r.i <= 1 && r.scriptTick < 0 && !(CrewBoarding.vehicleSpeed(level, r.seat) <= CrewRules.BOARD_MAX_SPEED)) {
            mob.getNavigation().stop();
            r.lastProgress = now;
            return;
        }
        // getting in: the last step is the seat - a level move means "sit from here"; a hatch move drops into it first
        if (!r.exit && last && b.action != ShipRoute.HATCH_DOWN && r.scriptTick < 0) {
            r.atGoal = true;
            return;
        }
        // one at a time through the entry and each door / hatch (R3)
        if (r.scriptTick < 0 && !acquire(st, r, r.i)) {
            setQueued(r, true, now);                         // C1: bounded - CrewRules.queueHolds (no lastProgress refresh)
            mob.getNavigation().stop();
            Vec3 here = world(ship, r.snap, a.x + 0.5, a.y, a.z + 0.5);
            if (here != null) mob.getMoveControl().setWantedPosition(here.x, here.y, here.z, 0.6);
            return;
        }
        setQueued(r, false, now);
        if (r.scriptTick < 0 && r.best == Double.POSITIVE_INFINITY) {
            // K6: re-read the cells about to be entered; something solid there now -> stuck (re-plan)
            boolean seatGoal = last && !r.exit;                 // the seat cell (and the roof over it) is the goal itself
            if (!seatGoal) for (int dy = 0; dy <= 1; dy++) {
                char ch = r.snap.reread(level, b.x, b.y + dy, b.z);
                if (ch == ShipCells.SOLID || ch == ShipCells.HALF || ch == ShipCells.SEAT) r.blocked = true;
            }
            if (r.blocked) {
                CrewSeats.log("%s route blocked at (%d,%d,%d)", mob.getStringUUID(), b.x, b.y, b.z);
                return;
            }
            long[] doors = r.doorCells.get(r.i);
            // CREW-P1c: a hatch opens when the hand reaches it in the hatch move, a door just before stepping through
            boolean hatchMove = b.action == ShipRoute.HATCH_DOWN || b.action == ShipRoute.HATCH_UP;
            if (doors != null && hatchMove) r.pendingOpen = doors;
            else if (doors != null) for (long k : doors) openDoor(level, st, r, k);
        }
        Vec3 target = world(ship, r.snap, b.x + 0.5, b.y, b.z + 0.5);
        if (target == null) {
            r.blocked = true;
            return;
        }
        // user 11-18: a step up that is higher than a jump from where the mob really stands is climbed (CrewRules.stepNeedsClimb)
        // (decided once per step: the rise shrinks while the climb carries the body up)
        if (r.climbAt != r.i && r.scriptTick < 0 && b.action == ShipRoute.STEP_UP
                && CrewRules.stepNeedsClimb(target.y - mob.getY(), Math.hypot(target.x - mob.getX(), target.z - mob.getZ()))) {
            r.climbAt = r.i;
            CrewSeats.log("%s climbs a %.2f m step up at (%d,%d,%d)", mob.getStringUUID(), target.y - mob.getY(), b.x, b.y, b.z);
        }
        if (needsScript(level, r, ship, a, b) || r.climbAt == r.i) {
            script(level, mob, r, ship, a, b);
            return;
        }
        mob.getMoveControl().setWantedPosition(target.x, target.y, target.z, CrewRules.personalSpeed(bits(mob)));
        Vec3 me = mob.position();
        double horiz = Math.hypot(target.x - me.x, target.z - me.z);
        if (b.action == ShipRoute.STEP_UP && horiz < 1.3 && me.y < target.y - 0.3 && mob.onGround()) mob.getJumpControl().jump();
        double d = me.distanceTo(target);
        if (d < r.best - 0.25) {
            r.best = d;
            r.lastProgress = now;
        }
        boolean arrived = horiz < 0.35 && Math.abs(me.y - target.y) < 0.6
                || (b.action == ShipRoute.DROP || b.action == ShipRoute.STEP_DOWN) && horiz < 0.45 && mob.onGround() && me.y < target.y + 0.6;
        if (arrived) passed(level, mob, r, st, ship);
    }

    /**
     * Moves the body is carried through instead of walking: climbs and hatches; a drop deeper than 3 m (no fall damage, R12);
     * sliding out of a seat when leaving (a crew seat under a roof leaves no room to stand up); and stepping off a hatch that
     * stays open (there is no floor under it).
     */
    static boolean needsScript(ServerLevel level, CrewRouteRun r, Object ship, ShipRouteStep a, ShipRouteStep b) {
        if (ShipRoute.scripted(b.action)) return true;
        // container door3 / truck runs 11-17: a step up into a doorway under the roof edge - the jump knocks the head on the edge
        // and never gets up (a re-plan each time) -> carried, a one-cell climb
        if (b.action == ShipRoute.STEP_UP && (r.snap.cells.blocks(b.x, b.y + 2, b.z) || r.snap.cells.blocks(a.x, a.y + 2, a.z))) return true;
        if (r.exit && r.i == 1) return true;
        if (b.action == ShipRoute.DROP) return true;                // 3.6: every jump off the hull is a crouch-jump-land (no fall damage)
        if (r.snap.cells.at(a.x, a.y - 1, a.z) == ShipCells.TRAPDOOR) {
            Boolean open = HullDoorOps.isOpen(level, r.snap.yard(a.x, a.y - 1, a.z), r.snap.crew);
            return Boolean.TRUE.equals(open);
        }
        return false;
    }

    /** Which carried move a route step is (CREW-P1b 3.6 key frames). */
    static int moveOf(CrewRouteRun r, ShipRouteStep a, ShipRouteStep b) {
        switch (b.action) {
            case ShipRoute.VAULT: case ShipRoute.STEP_UP: return CrewMoves.CLIMB;
            case ShipRoute.HATCH_DOWN: return CrewMoves.HATCH_DOWN;
            case ShipRoute.HATCH_UP: return CrewMoves.HATCH_UP;
            case ShipRoute.DROP: return CrewMoves.JUMP_DOWN;
            default: return CrewMoves.SLIDE;
        }
    }

    /**
     * Carried moves (climb, hatch, jump, slide; 3.6): key frames of {@link CrewMoves} in ship-local coordinates, put at the world
     * point every tick END (no gravity flag: it would be saved), pose synced for the model.
     */
    static void script(ServerLevel level, PathfinderMob mob, CrewRouteRun r, Object ship, ShipRouteStep a, ShipRouteStep b) {
        int move = moveOf(r, a, b), k = Math.abs(b.y - a.y);
        if (r.scriptTick < 0) {
            double[] l = r.physicsOff && r.scriptFrom != null ? lastScriptEnd(r, a) : local(ship, r.snap, mob.position());
            r.scriptFrom = l != null ? l : new double[]{a.x + 0.5, a.y, a.z + 0.5};
            r.scriptLen = CrewMoves.ticks(move, k);
            r.scriptTick = 0;
            r.physicsOff = true;
            mob.noPhysics = true;
            mob.getNavigation().stop();
            r.endLift = 0;
            // code review C5: getting out, the last move ends on the real ground beside the hull (it may be a cell higher / lower)
            if (r.exit && r.i == r.route.size() - 1) {
                Vec3 tw = world(ship, r.snap, b.x + 0.5, b.y, b.z + 0.5);
                Vec3 g = tw == null ? null : CrewSeats.stand(level, tw.x, tw.y, tw.z);
                double lift = tw == null || g == null ? Double.NaN : CrewRules.exitLift(tw.y, g.y);
                if (Double.isFinite(lift)) r.endLift = lift;
                // user 11-18: every exit's landing is checked once the run is over (logged and lifted if inside the ground)
                CrewSeats.watchLanding(mob, Double.isFinite(lift) ? "route exit" : "route exit without ground near the station");
            }
        }
        r.scriptTick++;
        double t = Math.min(1, r.scriptTick / (double) r.scriptLen);
        if (r.pendingOpen != null && t >= CrewMoves.hatchOpenAt(move)) {
            ShipState st0 = SHIPS.get(r.shipId);
            if (st0 != null) for (long cell : r.pendingOpen) openDoor(level, st0, r, cell);
            r.pendingOpen = null;
        }
        double[] f = CrewMoves.frame(move, t, k);
        double tx = b.x + 0.5, ty = b.y, tz = b.z + 0.5;
        double endDy = CrewMoves.frame(move, 1, k)[1];
        double residual = (ty - r.scriptFrom[1]) - endDy;          // the start was not exactly on the cell floor
        double lx = r.scriptFrom[0] + (tx - r.scriptFrom[0]) * f[0], lz = r.scriptFrom[2] + (tz - r.scriptFrom[2]) * f[0];
        double ly = r.scriptFrom[1] + f[1] + residual * t;
        if (mob instanceof CrewMember m) m.setRouteAct((byte) f[2]);
        Vec3 w = world(ship, r.snap, lx, ly, lz);
        if (w != null && r.endLift != 0) w = w.add(0, r.endLift * t, 0);
        if (w != null) {
            mob.setPos(w.x, w.y, w.z);
            mob.setDeltaMovement(Vec3.ZERO);
            if (move != CrewMoves.HATCH_DOWN && move != CrewMoves.HATCH_UP && (a.x != b.x || a.z != b.z)) {
                Vec3 p0 = world(ship, r.snap, a.x + 0.5, a.y, a.z + 0.5), p1 = world(ship, r.snap, tx, a.y, tz);
                if (p0 != null && p1 != null) {
                    float yaw = (float) Math.toDegrees(Math.atan2(-(p1.x - p0.x), p1.z - p0.z));
                    mob.setYRot(yaw);
                    mob.setYBodyRot(yaw);
                    mob.setYHeadRot(yaw);
                }
            }
        }
        r.lastProgress = level.getGameTime();
        if (t >= 1) {
            ShipState st = SHIPS.get(r.shipId);
            if (!r.exit && r.i == r.route.size() - 1) {
                physicsOn(mob, r);
                r.atGoal = true;                                   // dropped into the seat: the goal sits it now
                return;
            }
            r.scriptTick = -1;
            if (st != null) passed(level, mob, r, st, ship);
            // the next move carried too (e.g. off a hatch left open): no tick with gravity in between
            boolean chain = r.i < r.route.size() && !r.atGoal && needsScript(level, r, ship, r.route.get(r.i - 1), r.route.get(r.i));
            if (!chain) physicsOn(mob, r);
        }
    }

    /** Chained scripts start exactly where the last one ended (the cell centre it reached). */
    private static double[] lastScriptEnd(CrewRouteRun r, ShipRouteStep a) {
        return new double[]{a.x + 0.5, a.y, a.z + 0.5};
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    static void physicsOn(PathfinderMob mob, CrewRouteRun r) {
        if (!r.physicsOff) return;
        r.physicsOff = false;
        r.scriptTick = -1;
        mob.noPhysics = false;
        mob.setDeltaMovement(Vec3.ZERO);
        // code review C8: tell VS "stands on this ship" only while still on (or in) its hull, not once on the ground / ship gone
        if (mob.level() instanceof ServerLevel sl) {
            Object ship = VsPhysics.loadedShipById(sl, r.shipId);
            AABB box = ship == null ? null : VsPhysics.worldBounds(ship);
            if (box != null && box.inflate(0.5, 0.5, 0.5).contains(mob.position())) HullDrag.markOnShip(mob, r.shipId);
        }
        if (mob instanceof CrewMember m) m.setRouteAct(CrewMember.ACT_NONE);
    }

    /** Stepped onto route[i]: next step; doors / locks behind are let go (a hatch column right away, a door once left). */
    static void passed(ServerLevel level, PathfinderMob mob, CrewRouteRun r, ShipState st, Object ship) {
        r.i++;
        r.best = Double.POSITIVE_INFINITY;
        r.lastProgress = level.getGameTime();
        int here = r.i - 1;
        for (int k = 1; k <= here; k++) {
            boolean hatch = HullLocks.hatchMove(r.route.get(k).action);
            if (here < k + (hatch ? 0 : 1)) continue;
            long[] doors = r.doorCells.remove(k);
            if (doors != null) for (long d : doors) {
                if (st.doors.passed(mob.getStringUUID(), d, occupied(level, ship, r.snap, d))) closeDoor(level, r.snap, d);
            }
        }
        // C1: let go of what no later step needs (a hatch is held until its landing cell is left / the seat taken)
        for (long k : HullLocks.release(r.held, r.locks, here)) release(st, r, k);
        if (r.exit && r.i >= r.route.size()) r.atGoal = true;
    }

    static boolean acquire(ShipState st, CrewRouteRun r, int k) {
        List<Long> want = new ArrayList<>();
        long[] d = r.locks.get(k);
        if (d != null) for (long x : d) want.add(x);
        for (long w : want) {
            UUID h = st.locks.get(w);
            if (h != null && !h.equals(r.crew)) {
                if (!r.queued) CrewSeats.log("%s waits at step %d/%d for %s (cell %s)", r.crew, r.i, r.route.size() - 1, h, yard(r.snap, w).toShortString());
                return false;
            }
        }
        for (long w : want) {
            st.locks.put(w, r.crew);
            r.held.add(w);
        }
        return true;
    }

    static void release(ShipState st, CrewRouteRun r, long cell) {
        if (r.crew.equals(st.locks.get(cell))) st.locks.remove(cell);
        r.held.remove(cell);
    }

    static void openDoor(ServerLevel level, ShipState st, CrewRouteRun r, long k) {
        BlockPos p = yard(r.snap, k);
        Boolean open = HullDoorOps.isOpen(level, p, r.snap.crew);
        if (open == null) return;
        st.doors.opening(k, !open);
        if (!open && HullDoorOps.set(level, p, true, r.snap.crew)) CrewSeats.log("%s opened %s", r.crew, p.toShortString());
    }

    static void closeDoor(ServerLevel level, HullSnapshot snap, long k) {
        BlockPos p = yard(snap, k);
        if (HullDoorOps.set(level, p, false, snap.crew)) CrewSeats.log("closed %s behind the crew", p.toShortString());
    }

    /** CREW-P1c: the bits a man's personal speed / reaction come from. */
    static long bits(Entity e) {
        return e.getUUID().getMostSignificantBits() ^ e.getUUID().getLeastSignificantBits();
    }

    static BlockPos yard(HullSnapshot snap, long key) {
        int x = (int) ((key >>> 42) & 0x1FFFFF) - (1 << 20), y = (int) ((key >>> 21) & 0x1FFFFF) - (1 << 20), z = (int) (key & 0x1FFFFF) - (1 << 20);
        return snap.yard(x, y, z);
    }

    /** Somebody (a crew member) stands in that cell now. */
    static boolean occupied(ServerLevel level, Object ship, HullSnapshot snap, long key) {
        BlockPos p = yard(snap, key);
        Vec3 w = VsPhysics.pointToWorld(ship, new Vec3(p.getX() + 0.5, p.getY(), p.getZ() + 0.5), false);
        if (w == null) return false;
        // the cell itself only (standing ON a hatch is not being in it); a seated rider never blocks a door (its head may reach up
        // into a hatch over its seat)
        AABB cell = new AABB(w.x - 0.45, w.y + 0.05, w.z - 0.45, w.x + 0.45, w.y + 0.95, w.z + 0.45);
        return !level.getEntitiesOfClass(PathfinderMob.class, cell, m -> CrewKinds.isCrew(m) && !m.isPassenger()).isEmpty();
    }

    // ------------------------------------------------------------------ ending (R8: the one way out)

    /** Ends {@code mob}'s run, whatever the reason: physics back, VS told it stands on the ship, queue and doors let go, never
     *  left in shipyard coordinates. Safe to call when there is no run. */
    public static void abort(ServerLevel level, PathfinderMob mob, String why) {
        abort(level, mob, why, true);
    }

    /**
     * {@code rescue}: code review C2 - a run that ends with the crew member still in / on the hull and not seated (seat taken by a
     * player, owner gone, order released, stopped mid-move) sets him down beside the vehicle (the P1 landing) instead of leaving
     * him under a 1-high roof with the hatch open. A re-plan keeps him where he is.
     */
    static void abort(ServerLevel level, PathfinderMob mob, String why, boolean rescue) {
        CrewRouteRun r = RUNS.remove(mob.getUUID());
        DIMS.remove(mob.getUUID());
        if (r == null) return;
        boolean onVehicle = !mob.isPassenger() && (r.physicsOff || r.onHull());
        physicsOn(mob, r);
        // set down first, then settle the doors: standing in the hatch he would keep it open (C2)
        if (rescue && onVehicle || !CrewRules.inWorld(mob.getX(), mob.getZ())) CrewBoarding.landBeside(level, mob, r.seat);
        ShipState st = SHIPS.get(r.shipId);
        if (st != null) {
            for (long k : new ArrayList<>(r.held)) release(st, r, k);
            Object ship = VsPhysics.loadedShipById(level, r.shipId);
            for (long d : st.doors.exit(mob.getStringUUID(), k -> ship != null && occupied(level, ship, r.snap, k))) closeDoor(level, r.snap, d);
        }
        CrewSeats.log("%s route ended (%s) at %s%s", mob.getStringUUID(), why, r, rescue && onVehicle ? ", set down beside the vehicle" : "");
    }

    /** The crew member is gone (died / unloaded): the bookkeeping, and the doors only he still had to pass close (C6, R7). */
    static void drop(CrewRouteRun r, @Nullable ServerLevel level) {
        RUNS.remove(r.crew);
        DIMS.remove(r.crew);
        ShipState st = SHIPS.get(r.shipId);
        if (st == null) return;
        for (long k : new ArrayList<>(r.held)) release(st, r, k);
        Object ship = level == null ? null : VsPhysics.loadedShipById(level, r.shipId);
        for (long d : st.doors.exit(r.crew.toString(), k -> ship != null && occupied(level, ship, r.snap, k)))
            if (level != null) closeDoor(level, r.snap, d);
    }

    /** VS deleting / TAOV pooling a ship (any thread): handled at the next tick END (N3). */
    public static void shipGone(long shipId) {
        GONE.add(shipId);
    }

    /** Server stopping (before the save): physics back on every loaded crew member on a run. */
    public static void clear(MinecraftServer server) {
        for (CrewRouteRun r : new ArrayList<>(RUNS.values())) {
            ServerLevel l = server == null ? null : server.getLevel(DIMS.get(r.crew));
            Entity e = l == null ? null : l.getEntity(r.crew);
            if (e instanceof PathfinderMob m) {
                boolean onVehicle = !m.isPassenger() && (r.physicsOff || r.onHull());
                physicsOn(m, r);
                // code review C2: stopping the server mid-move must not save him inside the hull (no order after the restart)
                if (onVehicle && l != null) CrewBoarding.landBeside(l, m, r.seat);
            }
        }
        RUNS.clear();
        DIMS.clear();
        DEFERRED.clear();
        SHIPS.clear();
        GONE.clear();
    }
}
