package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectRoofFixture;
import org.junit.Test;
import static com.yourname.radaraddon.dhground.DhGroundObjectChunk.*;
import static com.yourname.radaraddon.dhground.DhGroundObjectRoof.*;
import static com.yourname.radaraddon.dhground.DhGroundObjectRoofFixture.*;
import static org.junit.Assert.*;

public class DhGroundObjectRoofMeshTest {
    private static DhGroundObjectRoofFixture plateau(int height) throws ReflectiveOperationException {
        var f = new DhGroundObjectRoofFixture();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++)
            assertTrue(f.column(x, z, run(AIR, height, 320, 240), run(SOLID, MIN, height, 0)));
        f.page.mask = 1;
        assertFalse(f.page.hasCrowns());
        return f;
    }

    private static int kind(int[] words, int i) { return (words[i+2] >>> 24) & 15; }
    private static int axis(int[] words, int i) { return words[i] >>> 28; }
    private static int low(int[] words, int i) { return (short)words[i+1]; }
    private static int high(int[] words, int i) { return words[i+1] >> 16; }

    private static boolean face(int[] words, int material, int direction, int u, int q, int bottom, int top) {
        for (int i = 0; i < words.length; i += 4)
            if (kind(words,i) == material && axis(words,i) == direction
                    && (words[i] & 127) == u && ((words[i] >> 14) & 127) == q
                    && low(words,i) == bottom && high(words,i) == top) return true;
        return false;
    }

    @Test public void cliffLeavesStopAtTheirRealBaseAndNeverBridgeAir() throws Exception {
        var f = plateau(50);
        assertTrue(f.column(0,1, run(AIR,90,320,240), run(LEAVES,88,90,0x72),
                run(LEAVES,85,88,0x63), run(AIR,84,85,0x60), run(LEAVES,80,84,0x60),
                run(AIR,64,80,0x80), run(SOLID,MIN,64,0x04)));
        long span = f.page.crown(1);
        assertEquals(90,crownTop(span));
        assertEquals(85,crownBottom(span));
        assertEquals(0xf2,crownLight(span));
        assertEquals(64,f.page.y[1]);
        assertEquals(0x84,f.page.light[1] & 255);
        int[] words = DhGroundObjectRoofMesh.bake(f.page).words();
        assertTrue(face(words,SOLID,UP,0,1,64,64));
        assertTrue(face(words,SOLID,EAST,1,1,50,64));
        assertTrue(face(words,LEAVES,UP,0,1,90,90));
        assertTrue(face(words,LEAVES,DOWN,0,1,85,85));
        assertTrue(face(words,LEAVES,WEST,1,0,85,90));
        int leaves = 0;
        for (int i=0; i<words.length; i+=4) if (kind(words,i) == LEAVES) {
            assertTrue(low(words,i) >= 85 && high(words,i) <= 90);
            assertEquals(0x529b37,words[i+2] & 0xffffff);
            assertEquals(0xf2,words[i+3] & 255);
            leaves++;
        }
        assertEquals(6,leaves);
    }

    @Test public void ascendingColumnKeepsWaterBedAndSubmergedCliffUnderLeaves() throws Exception {
        var f = plateau(5);
        assertTrue(f.column(0,0, run(SOLID,MIN,-16,0), run(WATER,-16,-6,0x91), run(AIR,-6,-4,0xa0),
                run(LEAVES,-4,-2,0x80), run(AIR,-2,320,240)));
        var data = DhGroundObjectRoofMesh.bake(f.page);
        assertTrue(data.solid() && data.water());
        int[] words = data.words();
        assertTrue(face(words,LEAVES,WEST,0,0,-4,-2));
        assertTrue(face(words,WATER,UP,0,0,-6,-6));
        assertTrue(face(words,WATER,WEST,0,0,-16,-6));
        assertTrue(face(words,SOLID,UP,0,0,-16,-16));
        assertTrue(face(words,SOLID,WEST,0,1,-16,5));
    }

    @Test public void overlapLeavesOnlyTheTwoExposedStrips() throws Exception {
        var f = plateau(50);
        assertTrue(f.column(1,2,run(AIR,91,320,240),run(LEAVES,80,91,0),run(AIR,50,80,0),run(SOLID,MIN,50,0)));
        assertTrue(f.column(2,2,run(AIR,89,320,240),run(LEAVES,83,89,0),run(AIR,50,83,0),run(SOLID,MIN,50,0)));
        int[] words = DhGroundObjectRoofMesh.bake(f.page).words();
        assertTrue(face(words,LEAVES,EAST,2,2,80,83));
        assertTrue(face(words,LEAVES,EAST,2,2,89,91));
        assertFalse(face(words,LEAVES,WEST,2,2,83,89));
    }

    @Test public void incompleteGroundAndUnclaimedChunksNeverSupplyLeaves() throws Exception {
        var f = plateau(50);
        assertFalse(f.column(16,1,run(AIR,90,320,240),run(LEAVES,80,90,0),run(AIR,MIN,80,0)));
        assertFalse(f.column(16,2,run(AIR,90,320,240),run(LEAVES,80,90,0),run(WATER,MIN,80,0)));
        assertFalse(f.page.hasCrowns());
        assertTrue(f.column(16,3,run(AIR,90,320,240),run(LEAVES,80,90,0),run(SOLID,MIN,80,0)));
        int[] words = DhGroundObjectRoofMesh.bake(f.page).words();
        for (int i=0; i<words.length; i+=4) assertNotEquals(LEAVES,kind(words,i));
    }

    @Test public void worstCasePageReservesAllGroundAndWaterBeforeWholeCrowns() throws Exception {
        var f = new DhGroundObjectRoofFixture();
        for (int x=0; x<64; x++) for (int z=0; z<64; z++) {
            int delta = ((x+z)&1)*10, top = 80+delta, water = 60+delta, bed = 32+delta;
            assertTrue(f.column(x,z,run(AIR,top,320,240),run(LEAVES,top-2,top,0),
                    run(AIR,water,top-2,240),run(WATER,bed,water,240),run(SOLID,MIN,bed,0)));
        }
        f.page.mask = 65535;
        int[] words = DhGroundObjectRoofMesh.bake(f.page).words();
        int wet = 0, dry = 0, leaves = 0;
        for (int i=0; i<words.length; i+=4) {
            if (kind(words,i) == LEAVES) leaves++;
            if (axis(words,i) != UP) continue;
            if (kind(words,i) == SOLID) dry++;
            if (kind(words,i) == WATER) wet++;
        }
        assertEquals(4096,dry);
        assertEquals(4096,wet);
        assertTrue(leaves > 0);
        assertEquals(0,leaves % 6);
        assertTrue(words.length / 4 <= DhGroundObjectMeshBuild.MAX_VERTICES / 6);
    }
}
