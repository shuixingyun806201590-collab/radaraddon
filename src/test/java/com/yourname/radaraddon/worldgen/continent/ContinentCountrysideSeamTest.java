package com.yourname.radaraddon.worldgen.continent;

import org.junit.Test;

import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.*;
import static org.junit.Assert.*;

public class ContinentCountrysideSeamTest {
    private static final int Y = 80;

    private static final class Plot implements Output {
        final int bx, bz;
        final Material[] ground = new Material[256];
        final ContinentCountryside plan;

        Plot(Site site, int bx, int bz) {
            this.bx = bx;
            this.bz = bz;
            plan = new ContinentCountryside(site, bx, bz, this);
        }

        @Override public void put(int x, int y, int z, Material block) {
            assertTrue(x >= bx && x < bx + 16 && z >= bz && z < bz + 16);
            if (y == Y) ground[(z - bz) * 16 + x - bx] = block;
        }

        Material at(int x, int z) {
            int i = (z - bz) * 16 + x - bx;
            assertEquals(256, plan.used.length);
            assertEquals(ground[i] != null, plan.used[i]);
            return ground[i];
        }
    }

    // The first two-block change is exactly six samples beyond the edge column.
    // Both columns straddling the seam have the same base elevation.
    private static Plot slope(int bx, int bz, boolean alongX, int direction, int grade) {
        Plot plot = new Plot(new Site(Use.QUARRY, 16, 16, 48, 48, 16L), bx, bz);
        int pad = plot.plan.padding(true);
        assertEquals(6, pad);
        assertEquals(0, plot.plan.padding(false));
        for (int z = -pad; z < 16 + pad; z++) for (int x = -pad; x < 16 + pad; x++) {
            int coordinate = alongX ? bx + x : bz + z;
            int distance = direction > 0 ? coordinate - 15 : 16 - coordinate;
            plot.plan.sample(x, z, Y + grade * (Math.max(0, distance) / 3), true);
        }
        plot.plan.decorate(true);
        return plot;
    }

    @Test public void outcropSeesUphillAndDownhillSixBlocksAcrossEachEdge() {
        for (boolean alongX : new boolean[]{true, false}) for (int sign : new int[]{-1, 1}) {
            for (int grade : new int[]{-1, 1}) {
                Plot middle = slope(8, 8, alongX, sign, grade);
                for (int x = 15; x <= 16; x++) for (int z = 15; z <= 16; z++) {
                    Plot edge = slope(x & ~15, z & ~15, alongX, sign, grade);
                    assertNotNull(middle.at(x, z));
                    assertEquals(middle.at(x, z), edge.at(x, z));
                }
            }
        }
        assertNull(slope(0, 0, true, 1, 0).at(15, 15));
    }

    private static Plot field(int bx, int bz, boolean alongX) {
        // The channel follows world z=8 or x=8. No lane intersects it near the seam.
        Plot plot = new Plot(new Site(Use.GRAIN, -10, -10, 96, 76, alongX ? 1 : 0), bx, bz);
        assertEquals(1, plot.plan.padding(true));
        for (int z = -1; z <= 16; z++) for (int x = -1; x <= 16; x++) {
            plot.plan.sample(x, z, Y, true);
        }
        return plot;
    }

    @Test public void irrigationContinuesOverAllFourChunkEdges() {
        for (boolean alongX : new boolean[]{true, false}) {
            Plot middle = field(8, 8, alongX);
            middle.plan.decorate(true);
            for (int origin : new int[]{0, 16}) {
                Plot edge = field(alongX ? origin : 0, alongX ? 0 : origin, alongX);
                edge.plan.decorate(true);
                for (int local : new int[]{0, 15}) {
                    int x = alongX ? origin + local : 8, z = alongX ? 8 : origin + local;
                    assertEquals(Material.IRRIGATION, edge.at(x, z));
                    if (origin + local == 15 || origin + local == 16) {
                        assertEquals(middle.at(x, z), edge.at(x, z));
                    }
                }
            }
        }
    }

    @Test public void cliffMissingNeighbourAndUnsealedRimRejectIrrigation() {
        for (boolean alongX : new boolean[]{true, false}) for (int edge : new int[]{0, 15}) {
            int outside = edge == 0 ? -1 : 16;
            int x = alongX ? edge : 8, z = alongX ? 8 : edge;
            for (int height : new int[]{BLOCKED, Y - 2, Y + 2, Y - 1, Y + 1}) {
                Plot plot = field(0, 0, alongX);
                plot.plan.sample(alongX ? outside : x, alongX ? z : outside, height, true);
                plot.plan.decorate(true);
                if (height == Y - 1 || height == Y + 1) assertEquals(Material.TRAIL, plot.at(x, z));
                else assertNull(plot.at(x, z));
            }
            Plot stone = field(0, 0, alongX);
            stone.plan.sample(alongX ? outside : x + 1, alongX ? z + 1 : outside, Y, false);
            stone.plan.decorate(true);
            assertEquals(Material.TRAIL, stone.at(x, z));
        }
    }
}
