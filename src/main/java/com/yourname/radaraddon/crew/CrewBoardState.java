package com.yourname.radaraddon.crew;

/**
 * CREW-P1: one crew member's boarding state machine (card 3.1 / 3.2-4). Pure: the Minecraft goal feeds it an {@link In} each
 * step and carries out the returned action. Every way out of WALK / CLIMB that is not "sat down" releases the reservation.
 */
public final class CrewBoardState {
    private CrewBoardState() {}

    public static final int FOLLOW = 0, IDLE = 1, WALK = 2, CLIMB = 3, SEATED = 4;
    /** CREW-P1b: walking a hull route to the seat; leaving along a hull route to a station beside the vehicle. */
    public static final int ROUTE = 5, EXIT = 6;
    /** CREW-P1b 3.6: in line in front of the vehicle before mounting ("К машине!"), and after getting out. */
    public static final int FORM_IN = 7, FORM_OUT = 8;

    public static final int A_NONE = 0, A_MOVE = 1, A_WAIT_STOP = 2, A_SIT = 3, A_RELEASE = 4,
            A_GIVE_UP_FAR = 5, A_GIVE_UP_NO_SPOT = 6, A_GIVE_UP_TAKEN = 7;
    /** CREW-P1b actions: start walking the route; plan the route again; drop the route and use the P1 flow; done leaving;
     *  leave the P1 way (land at the dismount point); go on along the route; wait in place (queue / vehicle moving). */
    public static final int A_START_ROUTE = 8, A_REPLAN = 9, A_FALLBACK = 10, A_EXIT_DONE = 11, A_EXIT_FALLBACK = 12,
            A_ROUTE_MOVE = 13, A_WAIT = 14;
    /** CREW-P1b 3.6: stand at attention in line (counted as arrived); the line-up is over. */
    public static final int A_ATTENTION = 15, A_FORM_DONE = 16;

    /** FOLLOW when the owner can be followed (online, same dimension, alive, not on a ship), else IDLE. */
    public static int restState(boolean ownerOk, boolean ownerOnShip) {
        return ownerOk && !ownerOnShip ? FOLLOW : IDLE;
    }

    /** Stuck: no progress for STUCK_TICKS while not waiting in a queue (R3 / R10). */
    static boolean stuck(CrewBoardIn in) {
        return !in.queued() && in.now() - in.lastProgress() >= CrewRules.STUCK_TICKS;
    }

    public static CrewBoardOut step(int state, CrewBoardIn in) {
        if (state == ROUTE) return route(in);
        if (state == EXIT) return exit(in);
        if (state == FORM_IN) return formIn(in);
        if (state == FORM_OUT) return formOut(in);
        if (state != WALK && state != CLIMB) {
            if (state == SEATED) return new CrewBoardOut(SEATED, A_NONE, false);
            return new CrewBoardOut(restState(in.ownerOk(), in.ownerOnShip()), A_NONE, false);
        }
        int rest = restState(in.ownerOk(), in.ownerOnShip());
        if (!in.alive() || !in.ownerOk() || !in.loaded() || !in.mine()) return new CrewBoardOut(rest, A_RELEASE, true);
        if (state == WALK) {
            // code review 3: no standable point beside the vehicle (afloat, on a bridge): board directly when the seat is near,
            // the same reach the walk timeout allows; give up only when it is far
            if (!in.approachFound()) {
                if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);
                return new CrewBoardOut(rest, A_GIVE_UP_NO_SPOT, true);
            }
            // CREW-P1b: a hull route is ready -> walk it (wait while the vehicle moves: nobody gets on above 1 m/s)
            if (in.routeReady()) {
                if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED)) return new CrewBoardOut(WALK, A_WAIT, false);
                return new CrewBoardOut(ROUTE, A_START_ROUTE, true);
            }
            // P1's arrival beside the vehicle only without a hull route (with one, the station is the goal)
            boolean arrived = in.horiz() <= CrewRules.ARRIVE_HORIZONTAL && Math.abs(in.height()) <= CrewRules.ARRIVE_HEIGHT;
            if (arrived && !in.routePlanned()) return new CrewBoardOut(CLIMB, A_NONE, true);
            // CREW-P1b (R10): stuck on the way (blocked by a hull, a fence) -> re-plan once, then board directly or give up
            if (stuck(in)) {
                if (in.replans() < CrewRules.MAX_REPLANS) return new CrewBoardOut(WALK, A_REPLAN, false);
                if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);
                return new CrewBoardOut(restState(in.ownerOk(), in.ownerOnShip()), A_GIVE_UP_FAR, true);
            }
            if (in.now() - in.since() >= CrewRules.WALK_TIMEOUT_TICKS) {
                if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);
                return new CrewBoardOut(rest, A_GIVE_UP_FAR, true);
            }
            return new CrewBoardOut(WALK, A_MOVE, false);
        }
        // CLIMB
        if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED)) return new CrewBoardOut(CLIMB, A_WAIT_STOP, true);
        if (in.now() - in.since() < CrewRules.CLIMB_TICKS) return new CrewBoardOut(CLIMB, A_NONE, false);
        if (!in.seatFree()) return new CrewBoardOut(rest, A_GIVE_UP_TAKEN, true);
        return new CrewBoardOut(SEATED, A_SIT, true);
    }

    /** CREW-P1b ROUTE: on the way along the hull route to the seat. Leaving ROUTE (any state but ROUTE) = abort the run. */
    static CrewBoardOut route(CrewBoardIn in) {
        int rest = restState(in.ownerOk(), in.ownerOnShip());
        if (!in.alive() || !in.ownerOk() || !in.loaded() || !in.mine()) return new CrewBoardOut(rest, A_RELEASE, true);
        if (in.atGoal()) {
            if (!in.seatFree()) return new CrewBoardOut(rest, A_GIVE_UP_TAKEN, true);
            return new CrewBoardOut(SEATED, A_SIT, true);
        }
        if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED)) {
            // already on the vehicle: sit now rather than be thrown off; still on the ground: wait for it to stop
            if (in.onHull()) return in.seatFree() ? new CrewBoardOut(SEATED, A_SIT, true) : new CrewBoardOut(rest, A_GIVE_UP_TAKEN, true);
            return new CrewBoardOut(ROUTE, A_WAIT, false);
        }
        // route lost: already up on the vehicle -> board from here (never walk back off the roof); on the ground -> the P1 way
        if (!in.routeReady()) {
            if (in.onHull() && in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_FALLBACK, true);
            return new CrewBoardOut(WALK, A_FALLBACK, true);
        }
        if (stuck(in)) {
            if (in.replans() < CrewRules.MAX_REPLANS) return new CrewBoardOut(ROUTE, A_REPLAN, false);
            if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new CrewBoardOut(CLIMB, A_NONE, true);
            return new CrewBoardOut(rest, A_GIVE_UP_FAR, true);
        }
        return new CrewBoardOut(ROUTE, in.queued() ? A_WAIT : A_ROUTE_MOVE, false);
    }

    /** CREW-P1b EXIT (R2): leaving along the hull route; no seat reservation involved. Any failure lands the P1 way. */
    static CrewBoardOut exit(CrewBoardIn in) {
        int rest = restState(in.ownerOk(), in.ownerOnShip());
        if (!in.alive() || !in.loaded()) return new CrewBoardOut(rest, A_RELEASE, true);
        if (in.atGoal()) return new CrewBoardOut(rest, A_EXIT_DONE, true);
        if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED) || !in.routeReady()) return new CrewBoardOut(rest, A_EXIT_FALLBACK, true);
        if (stuck(in)) {
            if (in.replans() < CrewRules.MAX_REPLANS) return new CrewBoardOut(EXIT, A_REPLAN, false);
            return new CrewBoardOut(rest, A_EXIT_FALLBACK, true);
        }
        return new CrewBoardOut(EXIT, in.queued() ? A_WAIT : A_ROUTE_MOVE, false);
    }

    /** CREW-P1b 3.6 "К машине!": run to the place in line, stand at attention; all in line (or waited enough) -> mount. */
    static CrewBoardOut formIn(CrewBoardIn in) {
        int rest = restState(in.ownerOk(), in.ownerOnShip());
        if (!in.alive() || !in.ownerOk() || !in.loaded() || !in.mine()) return new CrewBoardOut(rest, A_RELEASE, true);
        if (in.groupReady()) return new CrewBoardOut(WALK, A_NONE, true);
        if (in.atSlot() || stuck(in)) return new CrewBoardOut(FORM_IN, A_ATTENTION, false);   // stuck on the way: counts as there
        return new CrewBoardOut(FORM_IN, A_MOVE, false);
    }

    /** CREW-P1b 3.6 out of the vehicle: run to the place in line, attention for FORM_HOLD_TICKS, then done. */
    static CrewBoardOut formOut(CrewBoardIn in) {
        int rest = restState(in.ownerOk(), in.ownerOnShip());
        if (!in.alive() || !in.loaded()) return new CrewBoardOut(rest, A_RELEASE, true);
        if (in.atSlot()) {
            if (in.now() - in.lastProgress() >= CrewRules.FORM_HOLD_TICKS) return new CrewBoardOut(rest, A_FORM_DONE, true);
            return new CrewBoardOut(FORM_OUT, A_ATTENTION, false);
        }
        if (stuck(in)) return new CrewBoardOut(rest, A_FORM_DONE, true);
        return new CrewBoardOut(FORM_OUT, A_MOVE, false);
    }

    /** What a saved state loads as: only FOLLOW / IDLE are kept (SEATED comes back through the riding link). */
    public static int loadState(int saved) {
        return saved == IDLE ? IDLE : FOLLOW;
    }

    /** What is saved: transient states save as FOLLOW. */
    public static int saveState(int state) {
        return state == IDLE ? IDLE : FOLLOW;
    }
}
