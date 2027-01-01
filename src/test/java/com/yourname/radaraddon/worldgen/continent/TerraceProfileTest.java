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

    @Test public void twoEdgesGiveEightEqualBandsIncludingAcrossChunkBoundary() {
        for (int width : new int[]{8, 24, 32, 40}) {
            var f = window(12, width, 1);
            for (int x = 0; x < width; x++) {
                int p = at(f, x - 12);
                assertEquals("width " + width + " x " + x, 1 + x * 8 / width, f.meadowAt(p,x,0));
            }
        }
        for (int width : new int[]{8,24,32}) {
            // Rebuild the 48x48 input at each of the 16 possible block offsets.
            for (int offset=0; offset<16; offset++) for (int origin = -offset; origin < width; origin += 16) {
                var f = window(origin,width,1);
                for (int row=-1;row<=1;row++) for (int i = -1; i <= 16; i++) {
                    int p = at(f,i)+row*f.stride;
                    if (f.oneSided(p)) {
                        double height = 64 + (origin + i + .5) / width;
                        f.crossing(p,origin+i,0,height,height + (double)f.downhillStep(p)/width);
                    }
                }
                for (int i = 0; i < 16; i++) {
                    int x = origin+i;
                    if (x >= 0 && x < width) assertEquals("shelf " + width + " x " + x,1 + x*8/width,f.meadowAt(at(f,i),x,0));
                }
            }
        }
    }

    @Test public void incompleteShelfUsesDensityOrLongShoulderWithoutReusingOldHints() {
        var f=window(0,80,1);
        int p=at(f,13);
        assertTrue(f.oneSided(p));
        assertEquals(5,f.meadow(p,130));
        for (int row=-1;row<=1;row++) for (int i=-1; i<=16; i++) {
            f.crossing(at(f,i)+row*f.stride,i,0,64+(i+.5)/40,Double.NaN);
            assertTrue(TerraceProfile.shoulder(i,0)>=120 && TerraceProfile.shoulder(i,0)<=140);
        }
        for (int i=0; i<16; i++) assertEquals(1+i/5,f.meadowAt(at(f,i),i,0));
        f.measure();
        for (int i=-1;i<=16;i++) f.crossing(at(f,i),i,0,66.25,Double.NaN);
        assertEquals(5,f.meadow(p,130));
    }

    @Test public void cliffsAndFlatsStaySolid() {
        var f = window(0,8,2);
        assertEquals(8,f.meadowAt(at(f,0),0,0));
        f.heights[at(f,3)-f.stride]=67;
        f.heights[at(f,0)-1]=63;
        f.measure();
        assertEquals(8,f.meadowAt(at(f,3),3,0));
        f = window(24,32,1);
        int p = at(f,0);
        f.crossing(p,24,0,64.5,64.5);
        assertEquals(8,f.meadowAt(p,24,0));
        Arrays.fill(f.heights,64);
        f.measure();
        for (int i=0;i<16;i++) {
            f.crossing(at(f,i),i,0,64.25,64.25);
            assertEquals(8,f.meadowAt(at(f,i),i,0));
        }
    }

    @Test public void onlyConnectedBanksCanBeCut() {
        var f = window(8,32,1);
        var shore = new TerraceShore(f.stride,2*TerraceProfile.FIELD);
        int first=at(f,-8);
        for (int gap : new int[]{-1,9}) {
            shore.reset();
            shore.source(first-1);
            for(int x=0;x<32;x++) {
                if(x!=gap && f.meadowAt(first+x,x,0)<8) shore.bank(first+x);
            }
            shore.connect();
            for(int x=0;x<32;x++) assertEquals(x<28 && (gap<0 || x<gap),shore.wet(first+x));
        }
        var legacy = new TerraceShore();
        legacy.source(0);
        for (int i=1;i<=8;i++) legacy.bank(i);
        legacy.connect();
        assertTrue(legacy.wet(7));
        assertFalse(legacy.wet(8));
    }
}
