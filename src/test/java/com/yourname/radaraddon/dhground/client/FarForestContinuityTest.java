package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMaterial;
import com.yourname.radaraddon.dhground.DhGroundMeshMath;
import com.yourname.radaraddon.dhground.DhGroundTile;
import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.dhground.DhGroundTile.*;

public class FarForestContinuityTest {
    static int crowns(int material,boolean reserved) {
        short[] h = new short[LATTICE*LATTICE], c = new short[CORNERS*CORNERS];
        Arrays.fill(h,(short)80);
        Arrays.fill(c,(short)80);
        byte[] codes = new byte[2*DhGroundColours.SAMPLES];
        for (int i=0;i<DhGroundColours.SAMPLES;i++) DhGroundColours.put(codes,i,0,material);
        var t = new DhGroundTile(0,0,0,(short)63,(short)-64,h,new short[N*N],new short[]{0},codes,null,c);
        int[] count = new int[2];
        DhGroundForest.emit(0,0,key -> t,id -> DhGroundLook.UNKNOWN,(x,z) -> reserved,
                (x,z,y,rx,rz,height,rgb,style) -> {
                    assertTrue(y < 81 && y+height > 81);
                    count[0]++;
                    if (x*x+z*z < 1800*1800) count[1]++;
                    return true;
                });
        assertTrue(count[0] <= DhGroundForest.LIMIT);
        return count[1];
    }

    @Test public void meadowAndWoodlandPairsHaveVisibleCrownsOnFlatGround() {
        int plain = crowns(DhGroundColours.GROUND,false);
        assertTrue(plain > 160);
        for (int kind : new int[]{DhGroundMaterial.BLUE_FLOWERS,DhGroundMaterial.YELLOW_FLOWERS,
                DhGroundMaterial.HEATHER,DhGroundMaterial.GRASS,DhGroundMaterial.MOSS})
            assertEquals(plain,crowns(kind,false));
        assertTrue(crowns(DhGroundMaterial.CANOPY,false)>plain);
        assertTrue(crowns(DhGroundMaterial.NEEDLES,false)>plain);
    }

    @Test public void noCrownsOverRoadRailWaterRockOrReservedPlots() {
        for (int kind : new int[]{DhGroundMaterial.ASPHALT,DhGroundMaterial.BALLAST,
                DhGroundMaterial.RURAL_BASE,DhGroundMaterial.RURAL_BASE+63,
                DhGroundColours.WATER,DhGroundColours.STONE})
            assertEquals(0,crowns(kind,false));
        assertEquals(0,crowns(DhGroundColours.GROUND,true));
    }

    private static DhGroundTile woodland(int middle, int corner) {
        short[] h = new short[LATTICE * LATTICE], c = new short[CORNERS * CORNERS];
        Arrays.fill(h, (short)middle);
        Arrays.fill(c, (short)corner);
        int[] truth = new int[DhGroundColours.SAMPLES];
        Arrays.fill(truth, TRUTH_LEAVES);
        return new DhGroundTile(2, 0, 0, (short)63, (short)-64, h, new short[N*N], new short[]{0},
                new byte[DhGroundColours.SAMPLES], truth, c);
    }

    @Test public void cliffBetweenFlatTilesLeavesBothBanksButNoOverhangingCrowns() {
        DhGroundTile low = woodland(80, 80), high = woodland(120, 120);
        int[] banks = new int[2];
        assertFalse(DhGroundForest.emit(0, 0, key -> keyTier(key) != 2 ? null : keyX(key) < 0 ? low : high,
                id -> DhGroundLook.UNKNOWN, (x,z) -> false, (x,z,bottom,rx,rz,height,rgb,style) -> {
                    assertTrue(x + rx < 0 || x - rx >= 0);
                    assertEquals((x < 0 ? 81 : 121) - 3, bottom, 0);
                    banks[x < 0 ? 0 : 1]++;
                    return true;
                }));
        assertTrue(banks[0] > 0 && banks[1] > 0);
    }

    @Test public void skirtFollowsDrawnFansEvenWhenEveryCellMiddleIsLevel() {
        DhGroundTile t = woodland(84, 80);
        assertTrue(DhGroundMeshMath.fan(t, 0, 0));
        int[] counts = new int[2];
        DhGroundForest.emit(0, 0, key -> keyTier(key) == t.tier ? t : null, id -> DhGroundLook.UNKNOWN,
                (x,z) -> false, (x,z,bottom,rx,rz,height,rgb,style) -> {
                    double centre = surface(t, x, z);
                    assertTrue(bottom + height > centre);
                    assertTrue(bottom <= surface(t, x - rx, z) - 1);
                    assertTrue(bottom <= surface(t, x + rx, z) - 1);
                    assertTrue(bottom <= surface(t, x, z - rz) - 1);
                    assertTrue(bottom <= surface(t, x, z + rz) - 1);
                    counts[0]++;
                    if (centre - bottom > 3) counts[1]++;
                    return true;
                });
        assertEquals(DhGroundForest.LIMIT, counts[0]);
        assertTrue(counts[1] > 0);
    }

    private static double surface(DhGroundTile t, int x, int z) {
        return DhGroundMeshMath.surfaceAt(t, Math.floorMod(x, t.size()) / (double)t.cell(),
                Math.floorMod(z, t.size()) / (double)t.cell());
    }
}
