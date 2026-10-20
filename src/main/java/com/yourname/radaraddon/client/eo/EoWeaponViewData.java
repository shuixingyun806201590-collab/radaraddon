package com.yourname.radaraddon.client.eo;

import java.util.UUID;

/** One frame of the full-screen warhead view, filled by MissileChaseCamController. Top-level render data. */
public final class EoWeaponViewData {
    /** Steerable seeker (cruise / AGM): draws the body-axis diamond and the aim box. */
    public boolean hemisphere;
    /** Body axis on screen, or null when unknown. */
    public int[] heading;
    public int boxX, boxY;
    public boolean tracked, altHeld, armed;
    public int elapsedTicks, remainTicks, maxTicks;
    /** EoClientSession.flightMode: 3 = TV command link, >= 0 read-only, < 0 legacy. */
    public int authority;
    public double speedKmh, altitudeM;
    public UUID watching;
}
