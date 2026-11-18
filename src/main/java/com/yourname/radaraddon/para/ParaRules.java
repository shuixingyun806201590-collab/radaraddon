package com.yourname.radaraddon.para;

import com.yourname.radaraddon.hullwalk.ShipRoute;

/**
 * PA-1 (card 3.1, 3.2, K6, K7, K9, K14): constants and small decisions of the paratrooper boarding. Pure, top-level.
 */
public final class ParaRules {
    private ParaRules() {}

    /** /radar_para spawn: per command and alive (loaded paratrooper entities) on the server. */
    public static final int SPAWN_MAX = 16, ALIVE_MAX = 64;
    public static final int SPAWN_OK = 0, SPAWN_BAD = 1, SPAWN_TOO_MANY = 2, SPAWN_FULL = 3;
    /** board: search radius around the player (world point) for a plane with free troop seats. */
    public static final double BOARD_RADIUS = 64;
    /** A* expansion budget per route (K6) and routes searched per server tick for one board order. */
    public static final int ROUTE_NODES = 20000, ROUTES_PER_TICK = 4;
    /** carrier speed in cells per tick on the level and on a ladder; gap kept to the carrier ahead (K7). */
    public static final double CARRIER_SPEED = 0.15, CLIMB_SPEED = 0.1, CARRIER_GAP = 1.5;
    /** K7: longest wait behind a carrier before going on anyway (two carriers meeting head-on must not lock up). */
    public static final long GAP_WAIT_MAX = 200;
    /**
     * queue points along an entry's outward normal (K7), arrival radius at a station, margin around the hull (K2).
     * QUEUE_STEP 1.5 -> 2.0 (user 11-18: one by one, keeping their distance - the same gap as {@link #FILE_GAP}).
     */
    public static final double QUEUE_STEP = 2.0, ARRIVE = 1.0, DETOUR_MARGIN = 2.0;
    /**
     * User 11-18 (PA-3 revision 3): boarding walkers go in single file - a walker stands while any walker ahead of him at
     * the same entry (a lower place in the queue, K7) is closer than this, and starts again once they are all this far off.
     */
    public static final double FILE_GAP = 2.0;
    /**
     * An outside station counts if the ground is at most this far under its feet (a floor up on landing gear / a hovering
     * hull: container taxi run 11-17, the floor 0.15 off the ground left no station at 1.1); the carrier lifts him the rest.
     */
    public static final double STATION_DROP = 1.6;
    /** world leg time limit, counting only ticks while the plane is not moving (K9). */
    public static final long WORLD_LEG_TICKS = 600;
    /** above this speed (m/s) nobody gets on or off, the world leg waits (TK-019 invariant 3). */
    public static final double MAX_BOARD_SPEED = 1.0;
    /** seat reservation renewal while boarding (P1 reservation lasts 600 t). */
    public static final long RESERVE_RENEW_TICKS = 200;
    /** shipyard coordinates start near 2.8e7: a paratrooper is never allowed this far out (K4). */
    public static final double WORLD_LIMIT = 2.7e7;

    /** A ground step above the station's feet still counts (a bump under a hull edge). */
    public static final double STATION_RISE = 0.6;

    /**
     * An outside station counts: the ground found under / near its feet is at most {@link #STATION_DROP} below them and at
     * most {@link #STATION_RISE} above. Not a number (no ground found): no.
     */
    public static boolean stationGround(double feetY, double groundY) {
        double drop = feetY - groundY;
        return Double.isFinite(drop) && drop <= STATION_DROP && -drop <= STATION_RISE;
    }

    public static int spawnCode(int n, int alive) {
        if (n < 1) return SPAWN_BAD;
        if (n > SPAWN_MAX) return SPAWN_TOO_MANY;
        if (alive + n > ALIVE_MAX) return SPAWN_FULL;
        return SPAWN_OK;
    }

    /** World leg timed out: only ticks while the plane stands still count (K9). */
    public static boolean worldLegTimedOut(long stillTicks) {
        return stillTicks >= WORLD_LEG_TICKS;
    }

    /**
     * A tick that counts towards {@link #WORLD_LEG_TICKS}: the plane stands still (K9) and he is not waiting his turn in the
     * line - standing for the one ahead (single file) or queued behind earlier orders at his entry (PA-3 code review 8.5 N4:
     * a stick of 12 or a long walk would otherwise time out in the line).
     */
    public static boolean countsStill(boolean planeMoving, boolean fileHold, int queuePlace) {
        return !planeMoving && !fileHold && queuePlace <= 0;
    }

    /**
     * Single file (user 11-18): stand while the nearest walker ahead of him at the same entry is closer than
     * {@link #FILE_GAP}; none ahead (not a number): walk.
     */
    public static boolean fileHold(double distToAhead) {
        return Double.isFinite(distToAhead) && distToAhead < FILE_GAP;
    }

    /**
     * Place in the queue at an entry (K7): how many walkers at the same entry were sent before him. Sent order is the order
     * number, not the tick - one board command sends a whole stick in the same tick (user 11-18: by tick they were all 0
     * and walked to the door as one crowd).
     */
    public static int queuePlace(long[] sentBefore, long mine) {
        int q = 0;
        for (long s : sentBefore) if (s < mine) q++;
        return q;
    }

    /** Whether a carrier may move on: the one ahead on the same route is far enough (or there is none). */
    public static boolean mayAdvance(double gapToAhead) {
        return Double.isNaN(gapToAhead) || gapToAhead >= CARRIER_GAP;
    }

    public static boolean inWorld(double x, double z) {
        return Double.isFinite(x) && Double.isFinite(z) && Math.abs(x) < WORLD_LIMIT && Math.abs(z) < WORLD_LIMIT;
    }

    /** Movement along a route this tick: climbing moves are slower. */
    public static double speedFor(int action) {
        return action == ShipRoute.CLIMB_UP || action == ShipRoute.CLIMB_DOWN ? CLIMB_SPEED : CARRIER_SPEED;
    }
}
