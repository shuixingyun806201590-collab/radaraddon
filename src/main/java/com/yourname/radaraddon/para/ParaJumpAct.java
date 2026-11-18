package com.yourname.radaraddon.para;

/**
 * PA-3 (card 3.1 / 3.7 / 3.8): the paratrooper's synced jump act ({@link ParatrooperEntity#jumpAct()}), set by the CREW side
 * at the schedule's nodes; the client poses it (parachute session's {@code ParatrooperPoses}). EXIT / FREEFALL / CANOPY are
 * inferred on the client from synced physics and have no number. Pure constants (no MC types). Top-level.
 */
public final class ParaJumpAct {
    public static final byte NONE = 0, STAND_UP = 1, HOOK_UP = 2, IN_DOOR = 3, LAND_ROLL = 4, GATHER = 5, CLIMB = 6;
    /** Card 3.3 / 3.8 H1: the head of the stick stands in the door at least this long before he goes. */
    public static final int DOOR_MIN_TICKS = 6;

    private ParaJumpAct() {}

    public static boolean valid(byte a) {
        return a >= NONE && a <= CLIMB;
    }

    /**
     * Rolling or gathering his canopy he holds his ground: no other mob pushes him (container 11-18: a comrade walking to his
     * slot shoved a gathering one 0.46 blocks; acceptance 3 asks <= 0.3 and the pose would slide). Both sides read it.
     */
    public static boolean holdsGround(byte a) {
        return a == LAND_ROLL || a == GATHER;
    }
}
