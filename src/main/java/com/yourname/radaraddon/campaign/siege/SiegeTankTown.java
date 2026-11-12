package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 S3 → S5: what the defending tanks need to know about one town under siege, as the siege glue last posted it
 * ({@link SiegeTankBoard#town}): its sectors (seeds = the tanks' goal points: each seed is a street cell inside its own sector),
 * who holds each sector, the town centre and radius. Pure Java, top-level (project rule for data types).
 */
public final class SiegeTankTown {
    public final int zone;
    public final SiegeSectors sectors;
    /** Per sector: {@link SiegeCapture#FOE}, {@link SiegeCapture#NEUTRAL} or {@link SiegeCapture#OURS} (the players). */
    public final int[] holder;
    public final int[] kinds;
    /** Per sector: its seed (street cell) and the seed's distance from the town centre. */
    public final double[] seedX, seedZ, reach;
    public double cx, cz, radius;
    /** The town's ground level (CampaignCityData.ey): the y a defender stands at when its sector's level is unknown. */
    public int level;
    /** Campaign clock (ticks) of the last post. */
    public long seen;

    public SiegeTankTown(int zone, SiegeSectors sectors) {
        this.zone = zone;
        this.sectors = sectors;
        int n = sectors.zones.size();
        holder = new int[n];
        kinds = new int[n];
        seedX = new double[n];
        seedZ = new double[n];
        reach = new double[n];
        for (int i = 0; i < n; i++) {
            SiegeZone z = sectors.zones.get(i);
            kinds[i] = z.kind;
            seedX[i] = z.x + 0.5;
            seedZ[i] = z.z + 0.5;
            holder[i] = SiegeCapture.FOE;
        }
    }

    public int count() {
        return holder.length;
    }

    /**
     * 11-12 audit: a sector's street level, or {@link Integer#MIN_VALUE} when it is unknown - a quarter's seed (A-D) is snapped onto
     * the nearest street or house-lot cell, and a lot cell has no street level: the saved seeds carry 0. Every hull cell in a quarter
     * failed the street-level test against 0, and a defender coming in there was put at y 1.
     */
    public int streetLevel(int sector) {
        if (sector < 0 || sector >= sectors.zones.size()) return Integer.MIN_VALUE;
        int l = sectors.zones.get(sector).level;
        return l > 0 ? l : Integer.MIN_VALUE;
    }

    /** The y a defender at sector's seed stands at (one over its street, else over the town's level). */
    public double seedY(int sector) {
        int l = streetLevel(sector);
        return (l == Integer.MIN_VALUE ? level : l) + 1.0;
    }

    void centre(double x, double z, double r) {
        cx = x;
        cz = z;
        radius = r;
        for (int i = 0; i < reach.length; i++) reach[i] = Math.hypot(seedX[i] - x, seedZ[i] - z);
    }
}
