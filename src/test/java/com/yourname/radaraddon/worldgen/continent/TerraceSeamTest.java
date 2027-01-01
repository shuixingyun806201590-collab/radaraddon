package com.yourname.radaraddon.worldgen.continent;

import org.junit.Test;
import static org.junit.Assert.*;

/** Render the same 64 x 64 world in independently surveyed 16 x 16 tiles.
 * Only the partition moves. Every tile is handed exactly its own 48 x 48 view. */
public class TerraceSeamTest {
    private static final int SIZE = 64, PAD = TerraceProfile.FIELD;
    private final TerraceProfile f = new TerraceProfile(PAD);
    private final TerraceShore shore = new TerraceShore(f.stride, TerraceProfile.RANGE - 1);
    private final double[] field = new double[f.heights.length];

    private static double surface(int x, int z, int width, int shape) {
        double along = switch (shape) {
            case 1 -> z - .5;
            case 2 -> (x + z - 32.5) / Math.sqrt(2);
            case 3 -> x - 19.5;
            default -> x - .5;
        };
        return 64 + (shape == 3 ? Math.max(0, along) : along) / width;
    }

    // Store the actual top in eighths plus the water flag. Raw layer indices
    // wrap 8 -> 1 at a whole-block rise, which is a single eighth of height.
    private void tile(int[] out, int bx, int bz, int width, int shape, boolean hint, boolean beach) {
        for (int p = 0; p < field.length; p++) {
            field[p] = surface(bx + p % f.stride - PAD, bz + p / f.stride - PAD, width, shape);
            f.heights[p] = (int) Math.ceil(field[p]) - 1;
        }
        f.measure();
        shore.reset();
        for (int p = 0; p < field.length; p++) {
            if (hint) f.crossing(p, field[p]);
            if (beach && f.heights[p] < 64) shore.source(p);
            if (beach && f.heights[p] == 64 && f.bank(p)) shore.bank(p);
        }
        if (beach) shore.connect();
        for (int dz = 0; dz < 16; dz++) for (int dx = 0; dx < 16; dx++) {
            int x = bx + dx, z = bz + dz;
            if (x < 0 || z < 0 || x >= SIZE || z >= SIZE) continue;
            int p = (dz + PAD) * f.stride + dx + PAD, y = f.heights[p];
            boolean bank = beach && y == 64;
            int n = bank ? f.shoreLayers(p, shore.distance(p)) : f.meadowAt(p);
            boolean wet = bank && n != 8 && shore.wet(p);
            out[z * SIZE + x] = ((y * 8 + n) << 1) | (wet ? 1 : 0);
        }
    }

    private void compare(int width, int shape, boolean hint, boolean beach) {
        int[] base = new int[SIZE * SIZE], shifted = new int[base.length];
        int wet = 0;
        for (int oz = 0; oz < 16; oz++) for (int ox = 0; ox < 16; ox++) {
            int[] out = (ox | oz) == 0 ? base : shifted;
            for (int z = -oz; z < SIZE; z += 16) for (int x = -ox; x < SIZE; x += 16)
                tile(out, x, z, width, shape, hint, beach);
            for (int i = 0; i < out.length; i++) {
                int x = i % SIZE, z = i / SIZE;
                if (out[i] != base[i]) fail("Partition changed layer or water at " + x + "," + z
                        + " offset " + ox + "," + oz + " width " + width);
                if (out == base) wet += out[i] & 1;
                if (x > 0 && ((x + ox) & 15) == 0) continuous(out[i - 1], out[i], x, z, width);
                if (z > 0 && ((z + oz) & 15) == 0) continuous(out[i - SIZE], out[i], x, z, width);
            }
        }
        assertEquals(beach, wet > 0);
    }

    private static void continuous(int a, int b, int x, int z, int width) {
        if (Math.abs((a >> 1) - (b >> 1)) > 1)
            fail("Jump at " + x + "," + z + " width " + width + " " + (a >> 1) + " -> " + (b >> 1));
    }

    @Test public void densityIsIndependentOfAll256ChunkOffsets() {
        compare(8, 0, true, false);
        compare(20, 1, true, false);
        compare(32, 2, true, false);
        compare(32, 3, true, false);
        compare(60, 0, true, false);
    }

    @Test public void connectedShoreAndFallbackAreIndependentOfAll256ChunkOffsets() {
        compare(24, 0, true, true);
        compare(32, 1, true, true);
        compare(48, 2, true, true);
        compare(20, 0, false, false);
        compare(32, 1, false, true);
    }
}
