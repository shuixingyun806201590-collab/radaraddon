package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.entity.PathfinderMob;

/**
 * SOLDIER-4D1 (PL-022): a soldier as the brain, the guns and the damage rules see it - whichever entity it is (SiegeSoldier now,
 * the player's soldier in SOLDIER-4D2). Kind, side, squad and member are read each time (the goal is built in the Mob's
 * constructor, before a spawn sets them). Top-level (project rule).
 */
public interface SoldierBody {
    PathfinderMob mob();

    int kind();

    /** SoldierSide ENEMY / FRIENDLY. */
    int side();

    int squad();

    int member();

    boolean hasGoal();

    double goalX();

    double goalZ();

    boolean recentlyHurt();

    boolean hitDirectlySince(int ticks);

    void shout(int line, long now);

    void setSoldierPose(int pose);

    /**
     * SOLDIER-4D2a (PL-022: follow first): a player's soldier catching up with its owner (following, over 12 blocks off) - its
     * path searches go first (SoldierPathBudget.takeFollow). False by default.
     */
    default boolean followPriority() {
        return false;
    }

    /** SOLDIER-4A-S: a round, rocket or missile left the weapon (clients draw the recoil); nothing by default. */
    default void fired() {
    }

    /**
     * SOLDIER-4B1: this soldier saw an enemy with its own eyes (not a trade's killer spot) at this point, at this tick - the
     * squad's fall-back direction comes from it. Kept by the campaign's soldier; nothing by default.
     */
    default void ownSighting(net.minecraft.world.phys.Vec3 at, long tick) {
    }

    /** SOLDIER-4B1: the last own sighting (ownSighting) and its tick; null / Long.MIN_VALUE / 2 by default. */
    default net.minecraft.world.phys.Vec3 threat() {
        return null;
    }

    default long threatAt() {
        return Long.MIN_VALUE / 2;
    }

    /**
     * SOLDIER-4B3: where to watch from cover with no threat known (null: no watch) - the player's soldier: its held spot's way or
     * its owner's look; the campaign's: none.
     */
    default net.minecraft.world.phys.Vec3 watchPoint(net.minecraft.server.level.ServerLevel l) {
        return null;
    }

    /** CampaignSource value its rounds carry; 0 = none (SoldierSide.stamp). */
    long stamp();

    /** Who it belongs to: squads, memory, the way out of a tank's path, sightings (SiegeGroup for the campaign's soldiers). */
    SoldierGroup group();
}
