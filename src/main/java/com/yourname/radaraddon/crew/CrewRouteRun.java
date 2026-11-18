package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.hullwalk.ShipRouteStep;
import com.yourname.radaraddon.hullwalk.mc.HullSnapshot;
import net.minecraft.core.BlockPos;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P1b (card 3.2): one crew member's walk along a hull route - getting in (station -> seat) or out (seat -> station). Memory
 * only (never saved: a boarding order is transient, TK-018 #4). {@link CrewRoutes} plans it and moves the crew member at server
 * tick END; the boarding goal reads atGoal / onHull / queued / lastProgress for {@link CrewBoardState}. Top-level.
 */
public final class CrewRouteRun {
    final UUID crew;
    final long shipId;
    final HullSnapshot snap;
    final List<ShipRouteStep> route;
    final boolean exit;
    /** Seat block (shipyard). */
    final BlockPos seat;
    /** Door / hatch cells (ship-local keys) the body passes on entering each step. */
    final Map<Integer, long[]> doorCells;
    /** Cells this run holds (entry queue, R3). */
    final Set<Long> held = new HashSet<>();
    /** Code review C1: cells to hold for each step ({@link com.yourname.radaraddon.hullwalk.HullLocks#locks}). */
    Map<Integer, long[]> locks = java.util.Collections.emptyMap();
    /** C1: waiting (for a lock / at the queue point beside a taken station) since this tick; -1 = not waiting. */
    long queueSince = -1;
    /** C5: getting out, the last move lands on the real ground (world height difference to the station cell, applied over it). */
    double endLift;

    /** Index of the step being entered; the crew member stands on step i-1. */
    int i = 1;
    long lastProgress;
    double best = Double.POSITIVE_INFINITY;
    int replans;
    boolean started, queued, atGoal, blocked;
    /** Scripted move (climb / hatch): tick within it, length, start point (ship-local feet); -1 = none. */
    int scriptTick = -1, scriptLen;
    double[] scriptFrom;
    boolean physicsOff;
    /** User 11-18: the route index whose step up is climbed (higher than a jump from the ground; CrewRules.stepNeedsClimb); -1 none. */
    int climbAt = -1;
    /** CREW-P1c: the hatch of the current hatch move, opened once the hand is up ({@link CrewMoves#hatchOpenAt}). */
    long[] pendingOpen;

    CrewRouteRun(UUID crew, long shipId, HullSnapshot snap, List<ShipRouteStep> route, boolean exit, BlockPos seat,
                 Map<Integer, long[]> doorCells, long now) {
        this.crew = crew;
        this.shipId = shipId;
        this.snap = snap;
        this.route = route;
        this.exit = exit;
        this.seat = seat.immutable();
        this.doorCells = doorCells;
        this.lastProgress = now;
    }

    /** Past the station (getting in) / still on the vehicle (getting out). */
    public boolean onHull() {
        return exit ? i < route.size() : i >= 2;
    }

    public boolean atGoal() {
        return atGoal;
    }

    public boolean queued() {
        return queued;
    }

    public long lastProgress() {
        return blocked ? Long.MIN_VALUE / 4 : lastProgress;
    }

    public ShipRouteStep current() {
        return route.get(Math.min(i, route.size()) - 1);
    }

    @Override
    public String toString() {
        return (exit ? "out" : "in") + " step " + i + "/" + (route.size() - 1) + (queued ? " queued" : "") + (atGoal ? " at goal" : "");
    }
}
