package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.*;

/** Water at the top of the sea spreads sideways into a newly cut bank.
 * Inputs are restricted to the 30x30 height window. Only original open water
 * may seed the walk, never a previously processed neighbour's waterlogged cap.
 * A cut which cannot be reached safely stays an uncut solid block. */
final class TerraceShore {
    private static final int[] STEPS = {1, -1, STRIDE, -STRIDE};
    private final short[] queue = new short[STRIDE * STRIDE];
    private final byte[] cells = new byte[STRIDE * STRIDE];
    private static final byte CUT = 1, WET = 2;
    private int tail;

    void reset() {
        Arrays.fill(cells, (byte) 0);
        tail = 0;
    }

    void source(int p) {
        cells[p] = WET;
        queue[tail++] = (short) p;
    }

    void bank(int p) { cells[p] = CUT; }

    void connect() {
        int head = 0;
        for (int d = 0; d < RADIUS && head < tail; d++) {
            int end = tail;
            while (head < end) {
                int p = queue[head++];
                for (int step : STEPS) {
                    int q = p + step;
                    if (q < 0 || q >= cells.length || cells[q] != CUT) continue;
                    if ((step == 1 && q % STRIDE == 0) || (step == -1 && p % STRIDE == 0)) continue;
                    source(q);
                }
            }
        }
    }

    boolean wet(int p) { return cells[p] == WET; }
}
