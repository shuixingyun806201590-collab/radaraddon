package com.yourname.radaraddon.radionet;

/**
 * PA-4 constants (card 3.1). Pure, {@code java.lang} only. Top-level.
 */
public final class AirdropCatalog {
    private AirdropCatalog() {}

    public static final String BLUEPRINT = "para-transport";
    public static final int SEATS = 12;
    public static final int ARMOR_COST = 120;
    public static final String ARMOR_LABEL = "IL-76 空投 N90M · " + ARMOR_COST + "券";
    /** Cheques for one seat. A full ship is {@code SEATS} times this. */
    public static final int COST_PER_SEAT = 5;
    public static final int PER_PLAYER = 1;
    public static final int COOLDOWN_TICKS = 6000;
    public static final double DROP_AGL = 80;
    public static final double DROP_SPEED = 35;
    public static final double IP_DIST = 1200;
    public static final double EXIT_DIST = 1500;
    public static final double SPAWN_DIST = 2400;
    public static final double ZONE_R = 256;
    public static final int MAX_PASSES = 2;
    public static final double GONE_DIST = 3000;
    public static final int SEAT_HOLD_TICKS = 40;
    public static final double MAX_RANGE = 2100;

    public static int cost(int n) {
        return COST_PER_SEAT * n;
    }
}
