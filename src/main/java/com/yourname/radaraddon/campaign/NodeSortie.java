package com.yourname.radaraddon.campaign;

/** Keep a single coherent rack sample, never sum unrelated peaks. */
final class NodeSortie {
    static final int KEEP = 3 * AirRules.MINUTE;
    long ship, seen, landed = -1;
    int aa, ground;
    void sample(long id, long now, boolean flying, int air, int strike) {
        boolean reset = ship != id || now < seen || now - seen > KEEP ||
                landed >= 0 && now - landed >= 20 * 30;
        if (reset || air + strike > aa + ground ||
                air + strike == aa + ground && strike > ground) {
            aa = air;
            ground = strike;
        }
        landed = flying ? -1 : reset || landed < 0 ? now : landed;
        seen = now;
        ship = id;
    }
    boolean airCombat() { return aa > ground; }
    static int fighters(int wave) { return wave == 2 ? 3 : 2; }
    static int next(int wave, boolean air) { return air && wave < 3 ? wave + 1 : 0; }
}
