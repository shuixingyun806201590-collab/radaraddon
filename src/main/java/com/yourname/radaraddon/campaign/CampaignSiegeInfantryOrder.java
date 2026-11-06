package com.yourname.radaraddon.campaign;

/**
 * PL-016 S3 -> S8: one infantry squad the siege director asked for, for town slot {@code town}: {@code count} soldiers (4-6) of
 * {@code kind} (0 mixed; the soldier runtime may define more) sent to sector {@code sector} at (x, z). Queued in
 * {@link CampaignCitySiege#infantryOrders}; the soldier runtime (SOLDIER-1) takes it; an order nobody took within 30 s is dropped.
 * Top-level data class (tick path).
 */
public final class CampaignSiegeInfantryOrder {
    public final int town, kind, count, sector;
    public final double x, z;
    /** Campaign clock when queued. */
    public final long at;

    public CampaignSiegeInfantryOrder(int town, int kind, int count, int sector, double x, double z, long at) {
        this.town = town;
        this.kind = kind;
        this.count = count;
        this.sector = sector;
        this.x = x;
        this.z = z;
        this.at = at;
    }
}
