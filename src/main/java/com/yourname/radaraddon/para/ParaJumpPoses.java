package com.yourname.radaraddon.para;

/**
 * PA-3 card 3.7 (the paratrooper's jump animation), pure: no client classes, so the server reads the durations too.
 * <ul>
 * <li>Set by the server (ParaJumpAct): STAND_UP, HOOK_UP, IN_DOOR, LAND_ROLL, GATHER. The server keeps a lander where he
 * is for {@link #LAND_ROLL_TICKS}, then sets GATHER; after {@link #GATHER_TICKS} it clears it to NONE and he trots to the
 * rally point.</li>
 * <li>Worked out on the client, not synced: EXIT ({@link #EXIT_TICKS} after he leaves the carrier in the air), FREEFALL,
 * CANOPY (riding the canopy; its opening shock sways him for {@link #CANOPY_SWAY_TICKS}).</li>
 * </ul>
 * The angles ({@code progress -> radians}) come with the client part. Top-level.
 */
public final class ParaJumpPoses {
    private ParaJumpPoses() {}

    /** Up from the seat: knees and hips from bent to straight; then the carrier's own walk / climb takes over. */
    public static final int STAND_UP_TICKS = 10;
    /** Right hand up to the static line and the hook clipped on; then held there. */
    public static final int HOOK_UP_TICKS = 15;
    /** Out of the door: arms forward and back in, leaning out up to 35 degrees and back. */
    public static final int EXIT_TICKS = 6;
    /** The parachute landing fall: feet, calf, thigh, back to the ground, one roll over. The server holds him still this long. */
    public static final int LAND_ROLL_TICKS = 16;
    /** Kneeling, pulling the canopy in hand over hand. The server holds him still this long, then clears it to NONE. */
    public static final int GATHER_TICKS = 40;
    /** The canopy's opening shock: a sway of 12 degrees dying out over this long from the canopy's first tick. */
    public static final int CANOPY_SWAY_TICKS = 30;
    /** Between two worked-out states (EXIT / FREEFALL / CANOPY) the angles blend over this long. */
    public static final int BLEND_TICKS = 3;
}
