package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundColours;
import com.yourname.radaraddon.dhground.DhGroundMaterial;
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
}
