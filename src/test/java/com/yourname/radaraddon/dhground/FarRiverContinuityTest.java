package com.yourname.radaraddon.dhground;

import java.util.Arrays;
import org.junit.Test;
import static com.yourname.radaraddon.dhground.DhGroundTile.*;
import static org.junit.Assert.*;

public class FarRiverContinuityTest {
    private static DhGroundTile tile(int tier, int tx, int bank) {
        short[] h = new short[LATTICE * LATTICE], c = new short[CORNERS * CORNERS];
        Arrays.fill(h, (short) bank);
        Arrays.fill(c, (short) bank);
        return new DhGroundTile(tier, tx, 0, (short) 63, (short) -64, h, new short[N*N])
                .withCorners(c).withWater(DhGroundFine.filled(c.length), DhGroundFine.filled(h.length));
    }

    @Test public void everyCoarseWaterHitSurvivesEvenWhenThreeQuartersAreDry() {
        for (int tier = 1; tier < TIERS; tier++) {
            DhGroundTile t = tile(tier, 0, 86);
            int corner = 4 * CORNERS + 4;
            t.cornerWater[corner] = 82;
            t.corners[corner] = 73;
            int[] kinds = DhGroundColours.kinds(t);
            int singles = 0;
            for (int i = 0; i < DhGroundColours.SIDE; i++) for (int j = 0; j < DhGroundColours.SIDE; j++) {
                int hits = 0;
                for (int k = 0; k < 4; k++) {
                    double x = (i + .25 + .5 * (k & 1)) / 4, z = (j + .25 + .5 * (k >> 1)) / 4;
                    if (!Double.isNaN(DhGroundWater.surface(t, x, z))) hits++;
                }
                if (hits == 1) singles++;
                assertEquals(hits > 0, DhGroundColours.wet(kinds[i * DhGroundColours.SIDE + j]));
            }
            assertTrue("fixture must include the old majority-vote failure", singles > 0);
        }
    }

    @Test public void centreOnlyChannelsMeetAcrossTileSeamsAndUseTheirOwnElevatedLevel() {
        DhGroundTile west = tile(3, -1, 70), east = tile(3, 0, 70);
        for (DhGroundTile t : new DhGroundTile[]{west, east}) {
            for (int i = -1; i <= N; i++) t.heightWater[at(i, 3)] = (short)(82 + t.tx * N + i);
            for (int k = 0; k <= 256; k++) {
                double x = k / 32.0;
                assertEquals(82.55 + t.tx * N + x, DhGroundWater.surface(t, x, 3.5), 1e-8);
                assertTrue(Double.isNaN(DhGroundWater.surface(t, x, 2.5)));
            }
        }
        assertEquals(DhGroundWater.surface(west, N, 3.5), DhGroundWater.surface(east, 0, 3.5), 0);
    }

    @Test public void splitsCrossTheHaloWithoutLoweringBanksOrReplacingTrueDryColumns() {
        DhGroundTile t = tile(2, 0, 110);
        for (int j = -1; j <= N; j++) {
            t.heightWater[at(2, j)] = 82;
            t.heights[at(2, j)] = 75;
        }
        DhGroundFine fine = DhGroundWater.channelSplits(t, t.cornerWater, t.heightWater);
        assertNotNull(fine);
        assertEquals(N, fine.splitCells());
        assertTrue(fine.split(2, -1) && fine.split(2, N));
        for (int j = 0; j <= N; j++) assertTrue(fine.hasEdgeX(2, j));
        assertEquals(110, t.corner(2, 3));
        assertEquals(75, t.height(2, 3));
        assertTrue(Double.isNaN(DhGroundWater.surface(t, 2.5, 3)));
        t.heightWater[at(2, 3)] = NO_WATER;
        DhGroundTile truth = t.withSamples(t.heights, t.corners, new byte[t.heights.length], null, t.cornerWater, t.heightWater);
        assertNull(DhGroundWater.channelSplits(truth, truth.cornerWater, truth.heightWater));
        assertTrue(Double.isNaN(DhGroundWater.surface(truth, 2.5, 3.5)));
        DhGroundTile near = tile(0, 0, 72);
        near.heightWater[at(2, 3)] = 82;
        assertNull(DhGroundWater.channelSplits(near, near.cornerWater, near.heightWater));
    }

    @Test public void batchedSamplesExactlyMatchRenderedTrianglesIncludingHalo() {
        DhGroundTile t = tile(3, 0, 76);
        for (int j = -1; j <= N; j++) t.heightWater[at(2, j)] = (short)(86 - j);
        int stride = DhGroundColours.SUB * DhGroundColours.SUBS, margin = 5, wide = N * stride + 2 * margin;
        double[] ground = new double[wide * wide], water = new double[ground.length];
        for (int a = 0; a < wide; a++) for (int b = 0; b < wide; b++)
            ground[a*wide+b] = DhGroundColours.height(t, (a-margin+.5)/stride, (b-margin+.5)/stride);
        DhGroundWater.sampleGrid(t, ground, water, wide, margin, stride);
        for (int a = 0; a < wide; a++) for (int b = 0; b < wide; b++)
            assertEquals(DhGroundWater.surface(t, (a-margin+.5)/stride, (b-margin+.5)/stride), water[a*wide+b], 0);
    }
}
