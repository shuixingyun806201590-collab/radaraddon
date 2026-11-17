package com.yourname.radaraddon.hullwalk;

/**
 * Shared hull walking (CREW-P1b card 3.1): how a route may move. {@link #PARA} is the original paratrooper semantics (cabin cells
 * only, one-cell steps, ladders); {@link #CREW} is a crew member getting into a vehicle like a player: walks the roof / deck
 * (exterior), climbs up to 3 cells with a climbing animation (VAULT), drops up to 3, goes through wooden trapdoor hatches without a
 * ladder (HATCH_DOWN / HATCH_UP), stands on a closed hatch, and sits in a seat even with no head room above it. Pure, top-level.
 */
public final class ShipRouteOptions {
    /** Walk cells with no roof over them (deck, turret top). */
    public final boolean exterior;
    /** Highest scripted climb onto a neighbouring cell (0 = none); 1-cell steps are always jumps (STEP_UP). */
    public final int maxVault;
    /** Deepest drop onto a neighbouring cell (0 = none; 1-cell steps down are always STEP_DOWN). */
    public final int maxDrop;
    /** Go down / up through a wooden trapdoor hatch with no ladder; a closed hatch is something to stand on. */
    public final boolean hatches;
    /** The seat goal needs a free cell above it (a standing paratrooper sits down; a crew member slides in). */
    public final boolean seatHeadroom;

    public ShipRouteOptions(boolean exterior, int maxVault, int maxDrop, boolean hatches, boolean seatHeadroom) {
        this.exterior = exterior;
        this.maxVault = maxVault;
        this.maxDrop = maxDrop;
        this.hatches = hatches;
        this.seatHeadroom = seatHeadroom;
    }

    public static final ShipRouteOptions PARA = new ShipRouteOptions(false, 0, 0, false, true);
    public static final ShipRouteOptions CREW = new ShipRouteOptions(true, 3, 3, true, false);
}
