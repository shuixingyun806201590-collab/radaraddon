package com.yourname.radaraddon.worldgen.continent;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class TerraceProfileTest {
    private static TerraceProfile window(int origin, int width, int rise) {
        var f = new TerraceProfile(TerraceProfile.FIELD);
        for (int i = 0; i < f.heights.length; i++) {
            int x = origin + i % f.stride - TerraceProfile.FIELD;
            f.heights[i] = x < 0 ? 64 - rise : x < width ? 64 : 65;
        }
        f.measure();
        return f;
    }

    private static int at(TerraceProfile f, int dx) {
        return (TerraceProfile.FIELD + 8) * f.stride + TerraceProfile.FIELD + dx;
    }

    private static void guide(TerraceProfile f, int origin, int width) {
        for (int p = 0; p < f.heights.length; p++)
            f.crossing(p, 64 + (origin + p % f.stride - TerraceProfile.FIELD + .5) / width);
    }

    @Test public void twoEdgesGiveEightEqualBandsIncludingAcrossChunkBoundary() {
        for (int width : new int[]{8, 24, 32, 40}) {
            var f = window(12, width, 1);
            guide(f, 12, width);
            for (int x = 0; x < width; x++) {
                int p = at(f, x - 12);
                assertEquals("width " + width + " x " + x, 1 + x * 8 / width, f.meadowAt(p));
            }
            for (int offset = 0; offset < 16; offset++) for (int origin = -offset; origin < width; origin += 16) {
                f = window(origin, width, 1);
                guide(f, origin, width);
                for (int i = 0; i < 16; i++) {
                    int x = origin + i;
                    if (x >= 0 && x < width) assertEquals(1 + x * 8 / width, f.meadowAt(at(f, i)));
                }
            }
        }
    }

    @Test public void shelfUsesDensityOrBoundedDistanceWithoutReusingOldHints() {
        var f = window(0, 80, 1);
        int p = at(f, 13);
        assertEquals(8, f.meadowAt(p));
        guide(f, 0, 40);
        assertEquals(3, f.meadowAt(p));
        for (int i = 0; i < 16; i++) assertEquals(1 + i / 5, f.meadowAt(at(f, i)));
        f.measure();
        for (int i = -1; i <= 16; i++) f.crossing(at(f, i), 66.25);
        assertEquals(8, f.meadowAt(p));
        for (int width : new int[]{8, 14, 15, 16, 20, 35}) {
            f = window(0, width, 1);
            int last = 0;
            for (int i = 0; i < Math.min(width, 16); i++) {
                int n = f.meadowAt(at(f, i));
                assertTrue(n >= last && n <= last + 1);
                last = n;
            }
            assertEquals(8, last);
        }
    }

    @Test public void cliffsAndFlatsStaySolid() {
        var f = window(0,8,2);
        guide(f, 0, 8);
        assertEquals(8,f.meadowAt(at(f,0)));
        f.heights[at(f,3)-f.stride]=67;
        f.heights[at(f,0)-1]=63;
        f.measure();
        assertEquals(8,f.meadowAt(at(f,3)));
        f = window(24,32,1);
        int p = at(f,0);
        for (int i = 0; i < f.heights.length; i++) f.crossing(i, 64.5);
        assertEquals(8, f.meadowAt(p));
        f.measure();
        f.crossing(p, 65.5);
        assertEquals(8, f.meadowAt(p));
        Arrays.fill(f.heights,64);
        f.measure();
        for (int i = 0; i < f.heights.length; i++) f.crossing(i, 64.25);
        for (int i = 0; i < 16; i++) assertEquals(8, f.meadowAt(at(f, i)));
    }

    @Test public void onlyConnectedBanksCanBeCut() {
        var f = window(8,32,1);
        guide(f, 8, 32);
        var shore = new TerraceShore(f.stride, TerraceProfile.RANGE - 1);
        int first=at(f,-8);
        for (int gap : new int[]{-1,9}) {
            shore.reset();
            shore.source(first-1);
            for(int x=0;x<32;x++) {
                if(x!=gap && f.bank(first+x)) shore.bank(first+x);
            }
            shore.connect();
            for(int x=0;x<32;x++) assertEquals(x<14 && (gap<0 || x<gap),shore.wet(first+x));
        }
        var legacy = new TerraceShore();
        legacy.source(0);
        for (int i=1;i<=8;i++) legacy.bank(i);
        legacy.connect();
        assertTrue(legacy.wet(7));
        assertFalse(legacy.wet(8));
    }
}
