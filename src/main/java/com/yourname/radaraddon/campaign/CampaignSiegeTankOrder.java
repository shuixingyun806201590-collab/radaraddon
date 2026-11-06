package com.yourname.radaraddon.campaign;

/**
 * PL-016 S3 -> S5: one ground counterattack the siege director asked for, for town slot {@code town} (CampaignCityData slot). The siege runtime only queues it
 * ({@link CampaignCitySiege#tankOrders}); the ground side (S5, CampaignGroundTanks) takes it off the queue, spawns up to
 * {@code count} defending tanks (never more than five alive for the siege) and drives them to the target sector at (x, z).
 * An order nobody took within 30 s is dropped. Top-level data class (tick path).
 */
public final class CampaignSiegeTankOrder {
    public final int town, count, sector;
    public final double x, z;
    /** Campaign clock when queued. */
    public final long at;

    public CampaignSiegeTankOrder(int town, int count, int sector, double x, double z, long at) {
        this.town = town;
        this.count = count;
        this.sector = sector;
        this.x = x;
        this.z = z;
        this.at = at;
    }
}
