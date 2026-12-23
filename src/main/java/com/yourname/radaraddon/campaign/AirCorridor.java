package com.yourname.radaraddon.campaign;

/** Use the player's early horizontal threshold, but only while VS is preparing this ship.
 * An actual slowdown or landing must reopen normal chunk demand, even in the VS grace period. */
final class AirCorridor {
    private AirCorridor() {}
    static boolean active(boolean was, double horizontal2, double early, double legacy,
                          double floor, boolean covered, boolean runway) {
        if (!covered || runway || !Double.isFinite(horizontal2)) return false;
        double enter = early > 0 ? Math.min(early, legacy) : legacy;
        double speed = Math.max(floor, was ? enter * .8 : enter);
        return horizontal2 >= speed * speed;
    }
}
