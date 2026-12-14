package com.yourname.radaraddon.ai.tac;

/**
 * PA-4: one transport's drop run. {@code heading} is radians, 0 = +Z, increasing toward +X
 * ({@code atan2(dx, dz)}). {@code passes} is the run now being flown (1 = the first); a return
 * increments it, and {@link AirdropCatalog#MAX_PASSES} ends the trip. {@code anyAboard} is written
 * by the airdrop side about once a second. {@code since} is 0 until the seats are full and the
 * run is released. Pure. Top-level.
 */
public final class GaDropOrder {
    public TacV zone;
    public double heading;
    public int phase = GaDropRun.INBOUND;
    public int passes = 1;
    public double since;
    public boolean anyAboard = true;
    public boolean steering, heavyCargo;
    public long lastSteerTick = -1;
    public double terrainFloor = Double.NEGATIVE_INFINITY;
    /** PA-5: the heading being flown (rad, rate-limited by GaDropRun; NaN until the first tick). */
    public double cmdHeading = Double.NaN;
    /** PA-5: the commanded climb (dir.y, slew-limited by GaDropRun). */
    public double climbCmd;
    /** PA-5: 1 = the downwind leg of the return circuit (fly to GaDropRun.downwind first), 0 = onto the run line. */
    public int leg;
    /** PA-5: the side of the run line the return circuit flies (+1 / -1). */
    public int side = 1;

    public GaDropOrder(TacV zone, double heading) {
        this.zone = zone;
        this.heading = heading;
    }
}
