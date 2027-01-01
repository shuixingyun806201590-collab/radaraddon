package com.yourname.radaraddon.worldgen.continent;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.worldgen.continent.ContinentCountryside.Material;

public class V9SceneryTest {
    static ContinentGuide coast(boolean modern, float erosion, boolean river, ContinentTrunkNet net) {
        int side = 128;
        float[] coast = new float[side*side], ero = coast.clone(), zero = coast.clone();
        Arrays.fill(ero, erosion);
        for (int i = 0; i < coast.length; i++) coast[i] = (i%side)*16 - 1016;
        int n = river ? 125 : 0;
        float[] x = new float[n], z = x.clone(), width = x.clone(), level = x.clone();
        for (int i=0; i<n; i++) x[i] = i*4-248;
        Arrays.fill(level,63);
        Arrays.fill(width,112);
        return new ContinentGuide(ContinentGuide.VERSION, 1234, new double[0], new double[0], -1024,-1024,
                side, side,16,coast,ero,zero,zero,zero,zero,x,z,width,level,new int[]{0,n},
                new ContinentLake[0],modern ? net : null,false);
    }

    @Test public void sparseMonochromeCoresNeverFillAnEightByEightSquare() {
        int core = 0, light = 0, total = 0, coloured = 0, colours = 0, feather = 0;
        for (int seed=0; seed<4; seed++) for (int z=-2560; z<2560; z+=64)
            for (int x=-2560; x<2560; x+=64) {
                int flowers = 0;
                boolean full = true;
                long ranks = 0;
                for (int a=x; a<x+8; a++) for (int b=z; b<z+8; b++) {
                    double weight = WildlandField.cover(seed,a,b);
                    int flower = WildlandField.flower(seed,a,b);
                    int plant = WildlandField.meadow(seed,a,b,false) >>> 4 & 15;
                    total++;
                    if (weight < 1) full = false;
                    if (weight > 0) coloured++;
                    if (weight > 0 && weight < 1) feather++;
                    if (weight == 0 && plant == WildlandField.GRASS) light++;
                    ranks |= 1L << WildlandField.rank(seed,a,b);
                    if (plant >= WildlandField.DAISY) {
                        assertTrue(weight > 0);
                        if (weight > .32) assertEquals(flower,plant);
                        colours |= 1 << plant;
                        flowers++;
                    }
                }
                assertEquals(-1L,ranks);
                assertTrue(flowers <= 24);
                if (full) { assertEquals(24,flowers); core++; }
            }
        assertEquals(.35, coloured/(double)total, .023);
        assertTrue(core > 100 && feather > total/10 && light > total/10);
        assertEquals((1<<WildlandField.BLUE) | (1<<WildlandField.DANDELION) | (1<<WildlandField.HEATHER), colours);
    }

    @Test public void bayCapesAndBarsShareSolidTopAndLeaveOpenChannelsAlone() {
        var net = ContinentTrunkNet.EMPTY;
        var old = coast(false,.1f,false,net);
        var bay = coast(true,.65f,false,net);
        var cape = coast(true,.08f,false,net);
        var delta = coast(true,.08f,true,net);
        assertNull(CoastArchetype.bed(old,18,0));
        assertEquals(CoastArchetype.NONE,CoastArchetype.kind(old,18,0));
        assertEquals(CoastArchetype.BAY,CoastArchetype.kind(bay,18,0));
        assertEquals(CoastArchetype.CAPE,CoastArchetype.kind(cape,18,0));
        assertEquals(CoastArchetype.DELTA,CoastArchetype.kind(delta,18,58));
        assertTrue(CoastArchetype.bed(cape,18,0).low() > 76);
        assertTrue(CoastArchetype.bed(delta,18,58).high() <= 66);
        for (int x=-65; x<=65; x++) assertNull(CoastArchetype.bed(delta,x,0));
        int spikes = 0, fractional = 0;
        for (int z=-600; z<600; z++) for (int x=-55; x<=50; x++) {
            var b = CoastArchetype.bed(cape,x,z);
            assertSame(b,ContinentShaping.oceanBed(cape,-1500,x,z));
            assertEquals(b.low(), b.high());
            assertTrue(b.density(-1,b.low()) > 0 && b.density(1,b.low()+1)<0);
            if (x<-19 && b.high()>=67) spikes++;
            int h = CoastArchetype.bed(bay,x,z).high();
            int slices = CoastArchetype.sandLayers(bay,x,z,h);
            if (x>0 && slices>0 && slices<8) fractional++;
            if (x>=0 && x<50) assertTrue(Math.abs(CoastArchetype.bed(bay,x+1,z).low()-h) <= 1);
        }
        assertTrue(spikes>5);
        assertTrue(fractional > 5000);
    }

    @Test public void approachIsContinuousAndEveryFamilyHasDistinctRocks() {
        for (int family=0; family<8; family++) {
            var s = WonderSite.create(family*8,-581,-101,616L,.32);
            int prev = -1;
            for (int d=450; d>=0; d--) {
                double w = WonderApproach.intensity(d);
                int weight = (int)(1_000*w);
                if (prev >= 0) assertTrue(weight>=prev && weight-prev<10);
                prev = weight;
            }
            assertEquals(0, WonderApproach.intensity(450),0);
            assertEquals(1, WonderApproach.intensity(0),1.e-6);
            assertEquals(-1,WonderApproach.family(s,0,0,450));
            assertEquals(family,WonderApproach.family(s,0,0,0));
            assertNotNull(WonderApproach.stone(family,s,-1400,66,137,22));
        }
        for (int i=0;i<64;i++) {
            var w = new WonderLandmark(i,-42,65,819,300,140,0,0,0);
            assertFalse(w.name().isBlank());
            assertFalse(w.note().isBlank());
        }
    }

    @Test public void chosenLookoutFacesWonderAndCannotCollideWithEitherTrunk() {
        var g = coast(true,.28f,false,ContinentTrunkNet.EMPTY);
        var s = WonderSite.create(24,350,50,46215L,.22);
        var first = WonderVantage.choose(g,s);
        assertNotNull(first);
        assertEquals(first,WonderVantage.choose(g,s));
        double d = Math.hypot(s.x()-first.x(),s.z()-first.z())-s.radius();
        assertTrue(d>=180 && d<=260);
        assertTrue((s.x()-first.x())*first.dx()+(s.z()-first.z())*first.dz()>0);
        for (boolean rail : new boolean[]{true,false}) {
            var net = new ContinentTrunkNet(List.of(new TrunkSegment(first.x()-32,first.z(),first.x()+32,
                    first.z(),72,72,0,rail,null)));
            var other = WonderVantage.choose(coast(true,.28f,false,net),s);
            assertNotNull(other);
            assertFalse(net.reserved(other.x(),other.z(),12));
        }
        var beacon = WonderVantage.choose(coast(true,.1f,false,ContinentTrunkNet.EMPTY),
                WonderSite.create(48,35,0,98632L,.87));
        assertNotNull(beacon);
        assertEquals(WonderVantage.LIGHT,beacon.type());
        assertTrue(beacon.level() >= 72);
    }

    @Test public void allRotationsStayInsideOneOwnerChunkWithTheExpectedSilhouette() {
        int[] ground = new int[81];
        Arrays.fill(ground,70);
        for (int kind = 1; kind <= 3; kind++) for (int turn=0;turn<4;turn++) {
            int dx = turn==0 ? 1 : turn==2 ? -1 : 0;
            int dz = turn==1 ? 1 : turn==3 ? -1 : 0;
            var v = new WonderVantage(kind,-8,8,dx,dz,70);
            int[] count = new int[Material.values().length], extent = new int[2];
            v.build((x,y,z,m)->{
                assertTrue(v.owns(x&~15,z&~15));
                assertTrue(v.covers(x,z));
                count[m.ordinal()]++;
                extent[0] = Math.max(extent[0],y-70);
                extent[1] = Math.max(extent[1],(x-v.x())*dx+(z-v.z())*dz);
            },70,ground);
            if (kind == WonderVantage.LIGHT) {
                assertEquals(1,count[Material.BEACON.ordinal()]);
                assertEquals(15,extent[0]);
            } else if (kind == WonderVantage.WHARF) assertEquals(5,extent[1]);
            else {
                assertEquals(3,extent[0]);
                assertEquals(20,count[Material.PLANK.ordinal()]+count[Material.POST.ordinal()]);
            }
        }
    }
}
