package com.yourname.radaraddon.campaign.siege;

/**
 * PL-016 4.3: who stands in which sector. A body counts in the sector its block column lies in, within {@link #BAND} blocks above
 * or below the ground of that column (the runtime reads it from the loaded chunk the body stands in: a sector on a hillside spans
 * more than the band); players flying higher than {@link #FLY} above that ground do not count. Pure Java.
 */
public final class SiegeTally {
    /** Vertical band round a sector's ground level (PL-016 4.3). */
    public static final int BAND = 20;
    /** A player in an aircraft this far above the ground does not hold a sector. */
    public static final int FLY = 8;

    public final int[] players, enemies;

    public SiegeTally(int sectors) {
        players = new int[sectors];
        enemies = new int[sectors];
    }

    /** The sector a body at (x, y, z) over ground level `ground` stands in, or -1. aboardAircraft: the player sits in an aircraft. */
    public static int sectorOf(SiegeSectors sec, double x, double y, double z, int ground, boolean aboardAircraft) {
        int id = sec.at((int) Math.floor(x), (int) Math.floor(z));
        if (id < 0) return -1;
        if (Math.abs(y - ground) > BAND) return -1;
        if (aboardAircraft && y - ground > FLY) return -1;
        return id;
    }

    public void player(SiegeSectors sec, double x, double y, double z, int ground, boolean aboardAircraft) {
        int id = sectorOf(sec, x, y, z, ground, aboardAircraft);
        if (id >= 0) players[id]++;
    }

    public void enemy(SiegeSectors sec, double x, double y, double z, int ground) {
        int id = sectorOf(sec, x, y, z, ground, false);
        if (id >= 0) enemies[id]++;
    }
}
