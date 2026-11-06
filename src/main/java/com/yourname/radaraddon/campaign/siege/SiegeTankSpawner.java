package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S5: puts one defending tank into a town for {@link SiegeTankPlan#consume} (the game: a campaign T-72 unit; the offline
 * checks: a counter). Top-level (project rule).
 */
public interface SiegeTankSpawner {
    /** One tank for {@code town}, holding sector {@code hold}, coming in at the seed of sector {@code in}; false = could not. */
    boolean spawn(SiegeTankTown town, int hold, int in);
}
