package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.debug.AirCombatProbe;

/** Standalone (-ea). Volumes are requests passed to CBC, not particle lifetimes or FPS. */
public final class CbcSmokeChecks {
    private static int count(int mask) {
        if ((mask & ~1023) != 0) throw new AssertionError("unknown smoke slot");
        return Integer.bitCount(mask);
    }

    private static int burst(int rounds, int groups, int pressure) {
        CbcSmokeBudget smoke = new CbcSmokeBudget();
        int[] samples = new int[rounds];
        int limit = new int[] {48, 32, 20, 12}[pressure];
        int total = 0;
        for (int t = 0; t < 100; t++) {
            int n = 0;
            for (int i = 0; i < rounds; i++) {
                for (int g = 0; g < groups; g++) {
                    int k = count(smoke.select(23, t, i + 1, g, 80, pressure));
                    n += k;
                    samples[i] += k;
                }
            }
            assert n == limit : n;
            total += n;
        }
        for (int k : samples) assert k > 0 : "end of list starved";
        return total;
    }

    public static void main(String[] args) {
        CbcSmokeBudget b = new CbcSmokeBudget();
        assert count(b.select(1, 99, 1, 0, 16, 0)) == 3;
        assert count(b.select(1, 99, 2, 0, 101 * 101, 0)) == 2;
        assert count(b.select(1, 99, 3, 0, 320 * 320, 0)) == 1;
        for (int i = 0; i < 100; i++) b.select(1, 99, i, 0, 16, 0);
        assert b.select(1, 99, 999, 0, 16, 0) == 0;
        assert count(b.select(2, 99, 1, 0, 16, 0)) == 3;
        assert count(b.select(2, 35, Integer.MIN_VALUE, 0, 16, 0)) == 3;
        int slots = 0;
        for (int t = 0; t < 10; t++) slots |= b.select(3, t, 77, 0, 1, 0);
        assert slots == 1023 : "unvarying phase";

        assert CbcSmokeBudget.lifetime(149,0)==149;
        assert CbcSmokeBudget.lifetime(10,3)==10;
        assert CbcSmokeBudget.lifetime(149,3)==18;
        assert CbcSmokeBudget.lifetime(50,2)==32;
        assert CbcSmokeBudget.lifetime(100,1)==60;
        for (int p = 0; p <= 3; p++) for (int g : new int[] {1, 3}) {
            int total = burst(92, g, p);
            System.out.println("pressure=" + p + " requests=" + (92 * g * 10 * 100) + " forwarded=" + total);
        }

        AirCombatProbe.enable(false);
        assert CbcVisualWork.start() == 0;
        AirCombatProbe.enable(true);
        CbcVisualWork.endTick(CbcVisualWork.start(), 10, 3);
        CbcVisualWork.endDraw(CbcVisualWork.start());
        long[] counters = new long[AirCombatProbe.WORDS];
        AirCombatProbe.drain(counters, 0);
        assert counters[0] == (10L | 3L << 32);
        assert (int)counters[1] == 1 && (int)counters[2] == 1;
        AirCombatProbe.drain(counters, 0);
        assert counters[0] == 0 && counters[1] == 0 && counters[2] == 0;
        System.out.println("PASS density, pressure, fairness, world switch, probe");
    }
}
