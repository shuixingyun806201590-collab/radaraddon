package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.siege.SiegeDirector;
import java.util.SplittableRandom;

/** One ephemeral front. Called with the city's 1 Hz census. Never consumes a campaign RNG value. */
final class BattleRhythm {
    static final int SIGNAL = 1, NEAR = 2, FAR = 4, BED = 8;
    final SplittableRandom random;
    private int phase = -1, shots, salvo;
    private long seen = -1000, nextSignal, nextVolley;
    double x, z;

    BattleRhythm(long seed) { random = new SplittableRandom(seed); }

    boolean active(long now) { return phase >= 0 && now >= seen && now - seen <= 25; }

    void record(long now) { if (active(now) && shots < 100) shots++; }

    boolean cooling(long now) { return now < nextVolley; }

    int step(long now, int current, long cooldown) {
        if (current != SiegeDirector.BUILD && current != SiegeDirector.PEAK) {
            phase = -1;
            shots = 0;
            return 0;
        }
        boolean entering = !active(now);
        if (!entering && now == seen) return 0;
        boolean peak = current == SiegeDirector.PEAK;
        boolean assault = entering || (peak && phase != current);
        int mask = !entering && shots >= 6 ? BED : 0;
        shots = 0;
        seen = now;
        phase = current;
        if (assault && now >= nextSignal) {
            mask |= SIGNAL;
            nextSignal = now + 300;
        }
        if (!cooling(now)) {
            mask |= salvo++ % 3 == 1 ? FAR : NEAR;
            nextVolley = now + (peak ? cooldown : 2 * cooldown);
        }
        return mask;
    }
}
