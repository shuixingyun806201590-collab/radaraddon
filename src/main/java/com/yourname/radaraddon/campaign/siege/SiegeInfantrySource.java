package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S8 seam (SOLDIER-1, session_01AcTM7NHRCTVq31fGTHdZyN): the soldier runtime plugs itself in here
 * ({@code CampaignCitySiege.infantry = ...}) so the siege counts soldiers as enemies in its sectors and the director may order
 * squads; without it the siege runs with vehicles only. Implementations live on the server side; the siege calls them once a
 * second for each town under siege. Top-level interface (tick path).
 */
public interface SiegeInfantrySource {
    /** Soldiers can be ordered for this town (the soldier runtime is ready for it). */
    boolean available(Object level, int town);

    /** Soldiers alive for this town now (within SiegeDirector.INFANTRY_CAP). */
    int alive(Object level, int town);

    /** Adds each live soldier of the town to the tally (tally.enemy(sectors, x, y, z, ground)). */
    void count(Object level, int town, SiegeSectors sectors, SiegeTally tally);

    /** Soldiers of the town within {@code range} blocks of a (non-exempt) player now: "in contact" for the director's idle rule. */
    int contact(Object level, int town, double range);

    /** The siege of this town ended (taken, or the town gone): clear its soldiers. */
    void end(Object level, int town);
}
