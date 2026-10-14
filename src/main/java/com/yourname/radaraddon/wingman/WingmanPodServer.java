package com.yourname.radaraddon.wingman;

/** The independent EO runtime is the only optical updater for assembled pods. */
public final class WingmanPodServer {
    private WingmanPodServer() {}
    public static void tick(LoyalWingmanEntity wingman) {
        com.yourname.radaraddon.eo.EoWingmanStations.tick(wingman);
    }
}
