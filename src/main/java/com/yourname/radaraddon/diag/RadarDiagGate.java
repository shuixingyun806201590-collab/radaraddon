package com.yourname.radaraddon.diag;

/** 诊断记录总闸。默认关，不写存档。重启后回到关。 */
public final class RadarDiagGate {

    private static volatile boolean enabled;

    private RadarDiagGate() {}

    public static boolean on() {
        return enabled;
    }

    public static void set(boolean next) {
        enabled = next;
        if (next) {
            RadarDiagWorker.ensure();
        } else {
            RadarDiagWorker.poke();
        }
    }
}
