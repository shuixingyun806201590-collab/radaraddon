package com.yourname.radaraddon.munition;

/**
 * Rack bomb release, the numbers the server really uses (one source for {@code BombDropSafe.finishDrop},
 * {@code BreadMissileVsSafety} launch no-clip and the Norden bombsight solver, NB-1). Pure maths, no game classes; top-level class.
 * <ul>
 * <li>Release velocity (blocks/tick): the aircraft's world point velocity at the spawn point, clipped to {@link #SPEED_CAP},
 * plus {@link #EJECT_DOWN} along the ship's down axis plus {@link #HANG_PUSH} along the rack hang direction.</li>
 * <li>Launch no-clip: while the bomb is younger than {@link #NOCLIP_TICKS} ticks the level tick END adds {@link #NOCLIP_GRAVITY}
 * downward on top of its own flight step (the arrow tick does not apply its own gravity while no-physics, BombAero steps it anyway).
 * A bomb added from a block-entity tick gets that END already at age 0; one added before the entity loop (packet, scheduled
 * block tick) first ticks the same tick and gets it from age 1.</li>
 * </ul>
 */
public final class BombReleaseKinematics {
    /** Largest aircraft velocity a dropped bomb inherits, blocks/tick. Includes the 1000 m/s carrier range with margin for rotating off-centre racks. */
    public static final double SPEED_CAP = 64.0;
    /** Push off the rack along the ship's down axis, blocks/tick. */
    public static final double EJECT_DOWN = 0.32;
    /** Push along the rack hang direction, blocks/tick. */
    public static final double HANG_PUSH = 0.12;
    /** Launch no-clip window (ticks of age) and the extra gravity the END tick adds inside it, blocks/tick^2. */
    public static final int NOCLIP_TICKS = 8;
    public static final double NOCLIP_GRAVITY = 0.05;

    private BombReleaseKinematics() {}

    /**
     * Velocity a rack bomb leaves with. platform = aircraft point velocity at the spawn point (blocks/tick, world),
     * down = ship down axis (unit, world), hang = rack hang direction (unit, world). Written into out.
     */
    public static void releaseVelocity(double[] platform, double[] down, double[] hang, double[] out) {
        double px = platform[0], py = platform[1], pz = platform[2];
        double s2 = px * px + py * py + pz * pz;
        if (s2 > SPEED_CAP * SPEED_CAP) {
            double k = SPEED_CAP / Math.sqrt(s2);
            px *= k; py *= k; pz *= k;
        }
        out[0] = px + down[0] * EJECT_DOWN + hang[0] * HANG_PUSH;
        out[1] = py + down[1] * EJECT_DOWN + hang[1] * HANG_PUSH;
        out[2] = pz + down[2] * EJECT_DOWN + hang[2] * HANG_PUSH;
    }

    /** True when the END tick adds the no-clip gravity to a bomb of this age (tickCount). */
    public static boolean noclipGravityAt(int age) {
        return age < NOCLIP_TICKS;
    }
}
