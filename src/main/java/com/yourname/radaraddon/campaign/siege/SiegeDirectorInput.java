package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 4.5: what the siege director reads each step (the runtime fills it every 5 s; the offline simulation fills it too).
 * Counts since the last step are marked "new". Pure Java, top-level.
 */
public final class SiegeDirectorInput {
    /** Players in the town (radius + 200), alive or not. */
    public int players;
    public int infantryBase = SiegeDirector.INFANTRY_CAP;
    public boolean mechanized, airborne;
    /** Sectors held by the players / all sectors. */
    public int held, sectors;
    /** Sectors the players took / lost since the last step. */
    public int newTaken, newLost;
    /** Player deaths since the last step. */
    public int newDeaths;
    /** Damage taken since the last step, in whole-health units summed over players and their vehicles (1 = one full health bar). */
    public double newDamage;
    /** Enemy units within 60 of a player right now. */
    public int enemiesNear;
    /** Enemy tanks alive now (the director never asks for more than {@link SiegeDirector#TANK_CAP}). */
    public int liveTanks;
    public boolean helicopterOnCooldown;
    /** Any player flying (an anti-aircraft helicopter only makes sense then). */
    public boolean playersFlying;
    /** Any player in town in a VS vehicle (fixed-wing aircraft only attack vehicles; on foot only helicopters can hit them). */
    public boolean playersInVehicles;
    /** The capital (bomber formations only there). */
    public boolean capital;
    /** Infantry exists (PL-016 D7/S8); until then infantry is never ordered. */
    public boolean infantry;
    /** Soldiers alive for this town now (the director keeps them within {@link SiegeDirector#INFANTRY_CAP}). */
    public int liveInfantry;
    /** The sector a ground counterattack should go for (player-held, touching enemy ground, most recently taken), -1 none. */
    public int frontTarget = -1;
}
