package com.yourname.radaraddon.crew;

/**
 * CREW-P1: one crew member's boarding state machine (card 3.1 / 3.2-4). Pure: the Minecraft goal feeds it an {@link In} each
 * step and carries out the returned action. Every way out of WALK / CLIMB that is not "sat down" releases the reservation.
 */
public final class CrewBoardState {
    private CrewBoardState() {}

    public static final int FOLLOW = 0, IDLE = 1, WALK = 2, CLIMB = 3, SEATED = 4;

    public static final int A_NONE = 0, A_MOVE = 1, A_WAIT_STOP = 2, A_SIT = 3, A_RELEASE = 4,
            A_GIVE_UP_FAR = 5, A_GIVE_UP_NO_SPOT = 6, A_GIVE_UP_TAKEN = 7;

    /**
     * @param now            game time
     * @param since          game time the current state began
     * @param horiz          horizontal distance to the approach point (NaN = unknown)
     * @param height         height difference to the approach point
     * @param toSeat         world distance to the seat (NaN = unknown)
     * @param speed          vehicle speed m/s
     * @param mine           the reservation is still mine
     * @param ownerOk        owner online, same dimension, alive (TAOV crew: always true)
     * @param ownerOnShip    owner's position is on a ship (shipyard) -> unseated crew wait instead of following
     * @param loaded         the crew member's chunk is loaded
     * @param alive          the crew member is alive
     * @param approachFound  a standable approach point was found
     * @param seatFree       the seat has no rider
     */
    public record In(long now, long since, double horiz, double height, double toSeat, double speed, boolean mine,
                     boolean ownerOk, boolean ownerOnShip, boolean loaded, boolean alive, boolean approachFound, boolean seatFree) {}

    public record Out(int state, int action, boolean restartClock) {}

    /** FOLLOW when the owner can be followed (online, same dimension, alive, not on a ship), else IDLE. */
    public static int restState(boolean ownerOk, boolean ownerOnShip) {
        return ownerOk && !ownerOnShip ? FOLLOW : IDLE;
    }

    public static Out step(int state, In in) {
        if (state != WALK && state != CLIMB) {
            if (state == SEATED) return new Out(SEATED, A_NONE, false);
            return new Out(restState(in.ownerOk(), in.ownerOnShip()), A_NONE, false);
        }
        int rest = restState(in.ownerOk(), in.ownerOnShip());
        if (!in.alive() || !in.ownerOk() || !in.loaded() || !in.mine()) return new Out(rest, A_RELEASE, true);
        if (state == WALK) {
            if (!in.approachFound()) return new Out(rest, A_GIVE_UP_NO_SPOT, true);
            boolean arrived = in.horiz() <= CrewRules.ARRIVE_HORIZONTAL && Math.abs(in.height()) <= CrewRules.ARRIVE_HEIGHT;
            if (arrived) return new Out(CLIMB, A_NONE, true);
            if (in.now() - in.since() >= CrewRules.WALK_TIMEOUT_TICKS) {
                if (in.toSeat() <= CrewRules.DIRECT_BOARD_RADIUS) return new Out(CLIMB, A_NONE, true);
                return new Out(rest, A_GIVE_UP_FAR, true);
            }
            return new Out(WALK, A_MOVE, false);
        }
        // CLIMB
        if (!(in.speed() <= CrewRules.BOARD_MAX_SPEED)) return new Out(CLIMB, A_WAIT_STOP, true);
        if (in.now() - in.since() < CrewRules.CLIMB_TICKS) return new Out(CLIMB, A_NONE, false);
        if (!in.seatFree()) return new Out(rest, A_GIVE_UP_TAKEN, true);
        return new Out(SEATED, A_SIT, true);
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
