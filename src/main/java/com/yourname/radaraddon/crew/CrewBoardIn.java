package com.yourname.radaraddon.crew;

/**
 * CREW-P1: input of one {@link CrewBoardState#step}. now / since: game time and when the state began; horiz / height: to the
 * approach point; toSeat: world distance to the seat (NaN unknown); speed: vehicle m/s; mine: the reservation is still mine;
 * ownerOk: owner online, same dimension, alive (TAOV crew: true); ownerOnShip: owner on a ship; loaded: crew chunk loaded;
 * alive; approachFound: a standable approach point exists; seatFree: no rider.
 * <p>
 * CREW-P1b (card 3.2): lastProgress: tick the crew member last got nearer its goal (or was legitimately waiting); queued: waiting
 * its turn at an entry (R3, never counts as stuck); replans: route re-plans so far; routeReady: a hull route was found and is
 * ready to walk; onHull: standing on the vehicle (route already past the station); atGoal: the route reached its goal (seat or,
 * leaving, the station); routePlanned: a hull route exists (walking to its station: P1's "beside the vehicle" arrival does not
 * apply). CREW-P1b 3.6: atSlot: standing on its formation place; groupReady: the whole crew is in line (or waited long enough).
 * Top-level.
 */
public record CrewBoardIn(long now, long since, double horiz, double height, double toSeat, double speed, boolean mine,
                          boolean ownerOk, boolean ownerOnShip, boolean loaded, boolean alive, boolean approachFound, boolean seatFree,
                          long lastProgress, boolean queued, int replans, boolean routeReady, boolean onHull, boolean atGoal,
                          boolean routePlanned, boolean atSlot, boolean groupReady) {

    /** P1 callers: no route information (never stuck, no route). */
    public CrewBoardIn(long now, long since, double horiz, double height, double toSeat, double speed, boolean mine,
                       boolean ownerOk, boolean ownerOnShip, boolean loaded, boolean alive, boolean approachFound, boolean seatFree) {
        this(now, since, horiz, height, toSeat, speed, mine, ownerOk, ownerOnShip, loaded, alive, approachFound, seatFree,
                now, false, 0, false, false, false, false, false, false);
    }
}
