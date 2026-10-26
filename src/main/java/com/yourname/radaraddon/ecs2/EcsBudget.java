package com.yourname.radaraddon.ecs2;

/** Server cost bounds for one console scan (every 5 ticks while threats are present). */
public final class EcsBudget {
    /** Tracks considered per scan, after priority sort. */
    public static final int MAX_TARGETS = 16;
    /** Missile launches (VLS + fleet) per scan. */
    public static final int MAX_LAUNCH_PER_SCAN = 3;
    /** Threats handed to the CIWS per scan. */
    public static final int MAX_GUN_TARGETS = 8;
    /** RCWS stations driven per scan. */
    public static final int MAX_RCWS = 4;
    /** Ripple / salvo rounds against one threat in one scan. */
    public static final int MAX_ROUNDS_PER_THREAT_SCAN = 2;
    /** VLS minimum launch distance (the interceptor needs its boost to turn). */
    public static final double VLS_MIN_RANGE = 30;
    /** RCWS engages only slow platforms (blocks per tick). */
    public static final double RCWS_MAX_TARGET_BPT = 10;

    private EcsBudget() {}
}
