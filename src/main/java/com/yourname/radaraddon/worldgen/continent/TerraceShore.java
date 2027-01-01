package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;

import static com.yourname.radaraddon.worldgen.continent.TerraceProfile.*;

/** Water at the top of the sea spreads sideways into a newly cut bank.
 * Use the same bounded height window as the cut. Only original open water
 * may seed the walk, never a previously processed neighbour's waterlogged cap.
 * A cut which cannot be reached safely stays an uncut solid block. */
final class TerraceShore {
    private final int stride, reach;
    private final int[] steps;
    private final short[] queue;
    private final byte[] cells;
    private static final byte CUT = 1, WET = 2;
    private int tail;

    TerraceShore() { this(STRIDE, RADIUS); }

    TerraceShore(int stride, int reach) {
        this.stride = stride;
        this.reach = Math.min(reach, Math.min(RANGE, (stride - 16) / 2));
        steps = new int[]{1, -1, stride, -stride};
        queue = new short[stride * stride];
        cells = new byte[queue.length];
    }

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
        for (int d = 0; d < reach && head < tail; d++) {
            int end = tail;
            while (head < end) {
                int p = queue[head++];
                for (int step : steps) {
                    int q = p + step;
                    if (q < 0 || q >= cells.length || cells[q] != CUT) continue;
                    if ((step == 1 && q % stride == 0) || (step == -1 && p % stride == 0)) continue;
                    cells[q] = (byte) (WET + d + 1);
                    queue[tail++] = (short) q;
                }
            }
        }
    }

    boolean wet(int p) { return cells[p] >= WET; }

    int distance(int p) { return cells[p] - WET; }
}
