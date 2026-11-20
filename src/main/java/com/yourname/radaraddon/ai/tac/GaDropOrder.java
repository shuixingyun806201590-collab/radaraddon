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

    public GaDropOrder(TacV zone, double heading) {
        this.zone = zone;
        this.heading = heading;
    }
}
