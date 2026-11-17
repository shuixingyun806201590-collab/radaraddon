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

    /** FOLLOW when the owner can be followed (online, same dimension, alive, not on a ship), else IDLE. */
    public static int restState(boolean ownerOk, boolean ownerOnShip) {
        return ownerOk && !ownerOnShip ? FOLLOW : IDLE;
    }

    public static CrewBoardOut step(int state, CrewBoardIn in) {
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
            boolean arrived = in.horiz() <= CrewRules.ARRIVE_HORIZONTAL && Math.abs(in.height()) <= CrewRules.ARRIVE_HEIGHT;
            if (arrived) return new CrewBoardOut(CLIMB, A_NONE, true);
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

    /** What a saved state loads as: only FOLLOW / IDLE are kept (SEATED comes back through the riding link). */
    public static int loadState(int saved) {
        return saved == IDLE ? IDLE : FOLLOW;
    }

    /** What is saved: transient states save as FOLLOW. */
    public static int saveState(int state) {
        return state == IDLE ? IDLE : FOLLOW;
    }
}
