package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.dhground.client.DhGroundL1;
import com.yourname.radaraddon.worldgen.continent.WonderMesh;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.dhground.DhGroundSurfaceRule.*;
import static com.yourname.radaraddon.dhground.DhGroundTile.*;

public class FarTerrainContinuityTest {
    private static final DhGroundEnvelope PLAIN = new DhGroundEnvelope() {
        boolean feature(WonderMesh mesh,int x,int z,int r) { return false; }
        int surface(WonderMesh mesh,int x,int z,int estimate) { return estimate; }
    };

    private static DhGroundTile flat(int tx) {
        short[] h = new short[LATTICE*LATTICE], c = new short[CORNERS*CORNERS];
        Arrays.fill(h,(short)80);
        Arrays.fill(c,(short)80);
        return new DhGroundTile(2,tx,0,(short)63,(short)-64,h,new short[N*N]).withCorners(c);
    }

    @Test public void loadedBoxAndDhDeckPreserveBedAndWaterInActualTile() {
        int[] l0 = surface(new int[]{109,105,63,46,-64},new int[]{319,108,104,62,45},
                new int[]{AIR,BUILT,AIR,LIQUID,SOLID},5);
        int cap = DhGroundL1.kind(false,false,true,"minecraft:polished_deepslate",1);
        int web = DhGroundL1.kind(false,false,true,"minecraft:deepslate_tiles",1);
        int girder = DhGroundL1.kind(false,false,true,"minecraft:light_gray_concrete",2);
        // Unsorted DH runs: overhead chord, rail, deck, girder, water and bed. Gaps are implicit.
        int[][] layers = DhGroundL1.runs(new int[]{-64,46,107,115,105,108},
                new int[]{46,63,108,116,107,109},new int[]{SOLID,LIQUID,web,cap,girder,cap},6);
        int[] l1 = surface(layers[0],layers[1],layers[2],layers[2].length);
        assertArrayEquals(new int[]{45,62,F_OVERHANG|F_WATER},l0);
        assertArrayEquals(l0,l1);
        var tile = flat(0);
        var result = DhGroundTruthApply.apply(List.of(DhGroundL1.column(32,32,l1),
                new DhGroundTruthApply.Column(48,48,l0[0],l0[1],DhGroundTruthApply.L0)),
                key -> key == tile.key() ? tile : null,2).get(tile.key());
        assertEquals(45,result.corner(1,1));
        assertEquals(45,result.height(1,1));
        assertEquals(62,DhGroundWater.middleTop(result,1,1));
        assertEquals(62,DhGroundWater.cornerTop(result,1,1));
    }

    @Test public void thickNaturalCavesAndGroundedPavementRemainSolid() {
        int[] cave = surface(new int[]{105,63,-64},new int[]{108,104,62},new int[]{SOLID,AIR,SOLID},3);
        assertEquals(108,cave[0]);
        int[] road = surface(new int[]{80,-64},new int[]{81,79},new int[]{BUILT,SOLID},2);
        assertEquals(81,road[0]);
        int[] roadAboveRail = surface(new int[]{100,95,93,78,-64},new int[]{103,99,94,92,77},
                new int[]{BUILT,AIR,BUILT,AIR,SOLID},5);
        assertEquals(77,roadAboveRail[0]);
        assertEquals(F_OVERHANG,roadAboveRail[2]);
    }

    @Test public void smoothDryShoulderAcrossTileBoundaryKeepsActualSummitAndSea() {
        var west = flat(-1);
        var east = flat(0);
        west.heights[at(7,3)] = east.heights[at(-1,3)] = 160;
        west = west.withFine(DhGroundEnvelope.refine(west,null,PLAIN,null));
        east = east.withFine(DhGroundEnvelope.refine(east,null,PLAIN,null));
        int seam = west.fine.edgeZ[DhGroundFine.edgeZAt(8,3)];
        assertTrue(seam > 100 && seam < 160);
        assertEquals(seam,east.fine.edgeZ[DhGroundFine.edgeZAt(0,3)]);
        assertEquals(161,DhGroundFineSurface.surface(west,7.5,3.5),0);
        assertTrue(DhGroundFineSurface.surface(west,7.25,3.25) > 125);
        assertEquals(100,DhGroundEnvelope.shoulder(60,140,80,80,63,32));
        assertEquals(100,DhGroundEnvelope.shoulder(80,120,100,100,63,32));
        assertEquals(NONE,DhGroundEnvelope.shoulder(NONE,NONE,90,95,63,32));
    }

    @Test public void singleSideOutlierCannotCreateSpikeButSupportedRidgeSurvives() {
        assertEquals(88,DhGroundEnvelope.crest(80,80,4,80,80,255,80));
        assertEquals(157,DhGroundEnvelope.crest(80,80,4,80,80,157,155));
        assertEquals(160,DhGroundEnvelope.crest(160,80,4,80,80,80,80));
    }
}
