package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailParams;
import com.yourname.radaraddon.campaign.rail.RailPlanner;
import com.yourname.radaraddon.campaign.rail.RailTerrain;
import com.yourname.radaraddon.campaign.road.*;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

import static com.yourname.radaraddon.worldgen.continent.BridgeMaterial.*;
import static com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan.*;
import static org.junit.Assert.*;

/** Replay the same composed columns consumed by CARVERS and the two campaign builders. */
public class ContinentBridgeKitTest {
    private final ContinentBridgeKit kit = new ContinentBridgeKit();

    private static TrunkBridgeSpan span(int kind, int length) {
        return new TrunkBridgeSpan(0, 0, length, 0, 128, 80, kind);
    }

    private BridgeMaterial at(TrunkBridgeSpan s, int along, int lat, int y) {
        kit.draw(s, along, lat, 128, 48, s.kind() == H3 || s.kind() == R3 ? 48 : 62, 1);
        return kit.get(y);
    }

    @Test public void channelAndGorgeThresholds() {
        assertEquals(H1, classify(false,109,80,true));
        assertEquals(H2, classify(false,110,80,true));
        assertEquals(H3, classify(false,48,24,false));
        assertEquals(H3, classify(false,120,80,false));
        assertEquals(H1, classify(false,121,80,false));
        assertEquals(R1, classify(true,89,80,true));
        assertEquals(R2, classify(true,90,80,true));
        assertEquals(R3, classify(true,60,24,false));
        assertEquals(R3, classify(true,140,24,false));
        assertEquals(R1, classify(true,100,15,false));
    }

    @Test public void actualFootprintsHaveWideBaysAndPointedToes() {
        for (int kind : new int[]{H1,R1,R2}) {
            TrunkBridgeSpan s = span(kind, kind == H1 ? 109 : kind == R1 ? 120 : 192);
            int count = 0, last = -1;
            for (int a = 0; a <= s.length(); a++) {
                if (at(s,a,0,52) == null) continue;
                int first = a;
                while (a + 1 <= s.length() && at(s,a+1,0,52) != null) a++;
                int centre = (first + a) / 2;
                assertEquals(s.pierAlong(count++), centre);
                assertEquals(STEEL, at(s,centre,s.halfWidth(),52));
                assertNull(at(s,centre+1,s.halfWidth(),52));
                if (last >= 0) {
                    int gap = centre - last;
                    assertTrue(kind == H1 ? gap >= 24 && gap <= 32 : kind == R1 ? gap >= 18 && gap <= 22 : gap >= 36 && gap <= 48);
                }
                last = centre;
            }
            assertEquals(s.pierCount(), count);
            assertTrue(count >= 3);
        }
    }

    @Test public void decksHaveNoGapsOrDanglingGravelAndTrainsFit() {
        for (TrunkBridgeSpan s : List.of(span(H1,90),span(H2,110),span(H3,72),
                span(R1,105),span(R2,122),span(R3,128))) {
            for (int a=0; a<=s.length(); a++) for (int lat=-s.deckHalfWidth(); lat<=s.deckHalfWidth(); lat++) {
                BridgeMaterial deck = at(s,a,lat,128);
                assertNotNull("deck "+s.kind()+" / "+a+" / "+lat,deck);
                if (Math.abs(lat) == s.deckHalfWidth()) continue;
                if (s.rail() && Math.abs(lat) <= 1) {
                    assertEquals(BALLAST,deck);
                    assertNotNull(kit.get(127));
                }
                if (!s.rail()) assertTrue(deck == WHITE || deck == ASPHALT);
                for (int y=129; y<=134; y++) assertNull("clearance "+s.kind()+" / "+a+" / "+lat,kit.get(y));
            }
        }
    }

    @Test public void highwayForkHaunchAndCentreStripe() {
        var h = span(H1,96);
        int p = h.pierAlong(0);
        assertNull(at(h,p,0,123));
        assertNotNull(at(h,p-3,0,123));
        assertNotNull(at(h,p+3,0,123));
        assertNotNull(at(h,p,0,106));
        assertTrue(at(h,p+5,2,124).state.contains("half=top"));
        assertNull(at(h,p+11,2,124));
        assertEquals(WHITE,at(h,14,0,128));
        assertEquals(ASPHALT,at(h,17,0,128));
        assertEquals(GUARD,at(h,12,5,129));
        assertEquals(WARM,at(h,12,-5,130));
    }

    @Test public void dualTowersAreSymmetricAndLeaveSixtyClearBlocksAboveSea() {
        for (int len : new int[]{110,161,256}) {
            var s = span(H2,len);
            int towers = 0;
            for (int a = 0; a <= len; a++) if (at(s,a,1,188)==RED) towers++;
            assertEquals(2,towers);
            int pier = s.pierAlong(0);
            assertEquals(RED, at(s,pier,-1,188));
            assertEquals(RED, at(s,len-pier,1,188));
            assertEquals(GREY, at(s,pier,7,130));
            assertEquals(GREY, at(s,pier,3,172));
            for (int a=pier+5; a<=len-pier-5; a++) for (int lat=-6; lat<=6; lat++) {
                at(s,a,lat,128);
                for (int y=63; y<123; y++) assertNull(kit.get(y));
            }
            int anchors=0;
            for (int a=0; a<pier-2; a++) {
                BridgeMaterial block = at(s,a,6,130);
                if (block==BARS_X) anchors++;
                assertEquals(block,at(s,len-a,-6,130));
            }
            assertTrue("distinct stay anchors",anchors>=4);
        }
    }

    @Test public void gorgeRibsAndSpandrelsDoNotTouchTheFloor() {
        for (int kind : new int[]{H3,R3}) {
            var s=span(kind,96);
            for (int a=0;a<=96;a++) {
                assertEquals(s.archY(a),s.archY(96-a));
                assertEquals(kind==H3 ? POLISHED : COPPER,at(s,a,3,s.archY(a)));
                for(int lat=-4;lat<=4;lat++) {
                    at(s,a,lat,128);
                    assertTrue(kit.lowY()>64);
                }
            }
            assertNotNull(at(s,12,3,122));
            assertNull(at(s,13,3,122));
            assertNull(at(s,13,0,s.archY(13)));
            assertNotNull(at(s,0,3,s.archY(0)-5));
        }
    }

    @Test public void doubleArchWindowWarrenAndPortalMembers() {
        var stone = span(R1,100);
        int p = stone.pierAlong(1);
        for (int lat=-3;lat<=3;lat++) assertNull(at(stone,p,lat,122));
        assertNotNull(at(stone,p+1,2,122));
        assertNotNull(at(stone,p+10,3,125));
        assertNotNull(at(stone,p+10,3,126));
        assertEquals(BARS_X,at(stone,p,0,135));
        assertEquals(BARS_Z,at(stone,p,0,136));
        var warren=span(R2,140);
        assertEquals(COPPER,at(warren,7,4,138));
        assertEquals(STEEL,at(warren,7,0,138));
        assertEquals(BARS_X,at(warren,4,4,134));
        assertNull(at(warren,4,4,131));
        assertEquals(STEEL,at(warren,14,4,138));
    }

    @Test public void campaignRailUsesTheSameBlocksAndLeavesCreateTrackInPlace() {
        for (int kind : new int[]{R1,R2,R3}) {
            RailTerrain terrain = new RailTerrain() {
                public int ground(int x,int z) { return kind == R3 ? 42 : 62; }
                public int water(int x,int z) { return kind == R3 ? Integer.MIN_VALUE : 67; }
            };
            int len=kind==R1 ? 80 : 121;
            var b = new RailPlanner(terrain,new RailParams(),List.of()).buildLevelled(
                    List.of(new int[]{0,0,0,-1,101},new int[]{len,0,0,0,101}));
            assertEquals(len,b.track.size());
            boolean[] ballast = new boolean[len+1];
            var materials = EnumSet.noneOf(BridgeMaterial.class);
            for (int[] op : b.ops) {
                assertFalse(RailBuild.OFFLINE[op[3]].startsWith("minecraft:brick"));
                if (op[3] < RailBuild.BRIDGE) continue;
                BridgeMaterial m=BridgeMaterial.at(op[3]-RailBuild.BRIDGE);
                materials.add(m);
                assertEquals(m.state,RailBuild.OFFLINE[op[3]]);
                if (op[0]>=1 && op[0]<=len && op[2]==0) {
                    if (op[1]==100) ballast[op[0]]=m==BALLAST;
                    assertFalse(op[1]>100 && op[1]<=106);
                }
            }
            for (int x=1;x<=len;x++) assertTrue(ballast[x]);
            assertTrue(materials.contains(kind==R1 ? MASONRY : COPPER));
            assertTrue(materials.contains(BARS_X));
        }
    }

    private static RoadLine road(int length) {
        RoadLine line = new RoadLine();
        line.n=length+1;
        line.x=new int[line.n]; line.z=new int[line.n]; line.y=new int[line.n];
        line.dx=new float[line.n]; line.dz=new float[line.n]; line.kind=new byte[line.n];
        for (int i=0; i<line.n; i++) { line.x[i]=i; line.y[i]=129; line.dx[i]=1; line.kind[i]=RoadKind.BRIDGE; }
        return line;
    }

    private static RoadGroundProbe water(boolean protectedLamp) {
        return new RoadGroundProbe() {
            public int minY(){return -64;}
            public int maxY(){return 319;}
            public int floor(int x,int z){return 49;}
            public int classify(int x,int y,int z) {
                if (protectedLamp && x==40 && y==188 && z==1) return KEEP;
                return y<49 ? NATURAL : y<63 ? FLUID : AIR;
            }
        };
    }

    @Test public void campaignSectionsShareOneRunAndRespectProtectedTowerCells() {
        var line=road(160);
        var p=new RoadParams();
        boolean[] deck=new boolean[161];
        int[] lights={0};
        for(int i=0;i<line.sections(RoadSection.SECTION);i++) {
            assertTrue(RoadSection.ops(line,i,p,water(false),0,(x,y,z,op,lat)->{
                if(op<RoadKind.OP_BRIDGE)return;
                BridgeMaterial material=BridgeMaterial.at(op-RoadKind.OP_BRIDGE);
                if(x>=0&&x<=160&&z==0&&y==128) deck[x]=material==WHITE;
                if(y==188&&material==RED) lights[0]++;
            }));
        }
        for(boolean complete:deck)assertTrue(complete);
        assertEquals(4,lights[0]);
        assertFalse(RoadSection.ops(line,2,p,water(true),0,(x,y,z,op,lat)->fail("partial section")));
    }

    @Test public void preV9RailwayReplaysItsFrozenRouteAndPalette() {
        var params = new RailParams();
        params.legacyBridges = true;
        var old = new RailPlanner(new RailTerrain() {
            public int ground(int x,int z){ return 48; }
            public int water(int x,int z){ return 62; }
        },params,List.of()).buildLevelled(List.of(new int[]{0,0,0,-1,100},new int[]{100,0,0,0,100}));
        assertTrue(old.ops.stream().anyMatch(op -> RailBuild.OFFLINE[op[3]].equals("minecraft:bricks")));
        assertTrue(old.ops.stream().noneMatch(op -> op[3] >= RailBuild.BRIDGE));
    }

    @Test public void legacyRepairsContinueTheOldDeckWithoutV9Ops() {
        var line=road(160);
        var p=new RoadParams();
        p.v9Bridges=false;
        assertFalse(p.copy().v9Bridges);
        int[] oldDeck={0};
        assertTrue(RoadSection.ops(line,2,p,water(true),0,(x,y,z,op,lat)->{
            assertTrue(op<RoadKind.OP_BRIDGE);
            if(op==RoadKind.OP_DECK)oldDeck[0]++;
        }));
        assertEquals(11*RoadSection.SECTION,oldDeck[0]);
    }

    @Test public void flightAndRadarPreserveTheDifferenceBetweenDeckAndTower() {
        var s=span(H2,160);
        var net=new ContinentTrunkNet(List.of(new TrunkSegment(0,0,160,0,128,128,0,false,s)));
        float[] fields=new float[4], coast=new float[4];
        Arrays.fill(coast,800);
        var guide=new ContinentGuide(9,42,new double[]{0,0,256,256},new double[]{0,256,256,0},
                0,0,2,2,128,coast,fields,fields,fields,fields,fields,
                new float[0],new float[0],new float[0],new float[0],new int[]{0},new ContinentLake[0],net,false);
        assertEquals(189,TrunkFlightEnvelope.height(guide,40,0,63,63,true));
        assertEquals(129,TrunkFlightEnvelope.height(guide,40,0,63,63,false));
        assertEquals(210,TrunkFlightEnvelope.height(guide,40,0,210,63,true));
        assertEquals(Integer.MIN_VALUE,TrunkFlightEnvelope.height(null,40,0,Integer.MIN_VALUE,63,true));
        assertEquals(188,TrunkFlightEnvelope.ahead(net,40,-160,0,1,640));
        var pos=new Vec3(40,72,-500);
        var goal=new Vec3(40,68,1800);
        assertEquals(71,CampaignCombat.skim(goal,pos,63,50,63,0).y,0);
        assertEquals(214,CampaignCombat.skim(goal,pos,63,50,63,0,net).y,0);
        assertEquals(214,CampaignCombat.skim(new Vec3(40,68,110),new Vec3(40,120,-120),63,50,63,0,net).y,0);
    }
}
