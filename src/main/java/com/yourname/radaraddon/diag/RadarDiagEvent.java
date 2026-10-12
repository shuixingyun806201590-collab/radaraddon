package com.yourname.radaraddon.diag;

/** 一发武器记录。由后台线程写成一行，不在 tick 里拼字。 */
public final class RadarDiagEvent {

    public static final int LAUNCH = 1;
    public static final int HIT = 2;
    public static final int MISS = 3;
    public static final int BLAST = 4;
    public static final int SINK = 5;

    public final int kind;
    public final String weapon;
    public final long ship;
    public final long when;
    public final int distTenths;
    public final String shooter;

    public RadarDiagEvent(int kind, String weapon, long ship, long when, int distTenths, String shooter) {
        this.kind = kind;
        this.weapon = weapon == null ? "?" : weapon;
        this.ship = ship;
        this.when = when;
        this.distTenths = distTenths;
        this.shooter = shooter == null ? "" : shooter;
    }
}
