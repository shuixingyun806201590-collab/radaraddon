package com.yourname.radaraddon.crew.backend;

import org.jetbrains.annotations.Nullable;

/**
 * LOADER-OPEN-1 (PL-029, card 3.1): the gun an open-mode autoloader serves - a CBC cannon mount ({@link CrewLoadGunMount}) or
 * one of our trunnions ({@link CrewLoadGunTrunnion}). The autoloader's open mode talks to the gun only through this. Angles in
 * degrees; positions in the level the autoloader is in (the shipyard on a ship). Server thread. Top-level.
 */
public interface CrewLoadGun {
    /** The gun is still there, assembled, and the same gun ({@link #identity}). */
    boolean alive();

    /** The gun entity itself; another one = a new gun (the cycle on the old one ends). */
    Object identity();

    /** The bore ({@link CrewAutoloaderRules#BORE_EMPTY} ...). */
    int bore();

    /** The gun's QF breech; null = not one (not served). */
    @Nullable CrewQfBreech.Breech breech();

    /** Yaw: the gun's forward direction is (-sin, 0, cos) (Minecraft's yaw, CBC's cannonYaw). */
    double yawDeg();

    double pitchDeg();

    double pitchLo();

    double pitchHi();

    /** Shots fired (monotonic); &lt; 0 = not counted here (the autoloader counts the bore going from ready to empty). */
    long shots();

    /** {@link CrewAutoloaderRules#OWNER_NONE} ... {@link CrewAutoloaderRules#OWNER_PLAYER} (card 3.3), read now. */
    int owner();

    /**
     * r2 ladder level 1: pause whatever TAOV controller lays this gun for the loading window (through ScopeTaovBridge, the
     * scope's existing controller hold - no new Mixin). Returns the controllers held (0: none / no pause entry: level 2).
     * Idempotent; {@link #resume} undoes it on every exit path.
     */
    int pause();

    void resume();

    /** Renew the pause (a lease, review 2 #1) - every window tick. */
    void renew(long now);

    /** One elevation write toward {@code deg} (called at the end of the server tick, after every other writer); false: refused. */
    boolean writePitch(double deg);

    /** Give the elevation back (whatever was claimed for it). */
    void releasePitch();

    /** The breech face's centre with the gun at elevation {@code deg} and its yaw now. */
    double[] breechFace(double deg);

    /** The gun's yaw pivot (the anchor cell's centre) and how far behind it the breech block's centre is (blocks): {x, y, z, back}. */
    double[] pivotBack();

    /** Where the gun stands (the mount / trunnion block), for logs and the save. */
    net.minecraft.core.BlockPos at();

    /** Elevation writes this autoloader made (bench: acceptance 10 counts them). */
    long writes();
}
