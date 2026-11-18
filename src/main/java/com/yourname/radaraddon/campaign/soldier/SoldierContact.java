package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: one thing a soldier could shoot at, as the runtime saw it this look. Pure data, top-level (project rule).
 */
public final class SoldierContact {
    /** A player on foot (not aboard a VS vehicle), a player's ground / surface VS vehicle, a player's aircraft (VS). */
    public static final int PERSON = 0, GROUND = 1, AIR = 2;
    /** SOLDIER-4D2a: another side's soldier (id: its UUID's bits). Gunners only; counts as a person for target choice. */
    public static final int SOLDIER = 3;

    public final int type;
    /** Player UUID's bits (PERSON) or the VS ship id (GROUND / AIR). */
    public final long id;
    public final double dist;
    /** Line of sight from the soldier's eyes to the contact (blocks and hulls in between block it). */
    public final boolean visible;
    /** Campaign side (a campaign unit, the campaign's TAOV AI) or an exempt player: never shot (D7, CampaignCiws rules). */
    public final boolean protectedSide;

    public SoldierContact(int type, long id, double dist, boolean visible, boolean protectedSide) {
        this.type = type;
        this.id = id;
        this.dist = dist;
        this.visible = visible;
        this.protectedSide = protectedSide;
    }
}
