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
        assertEquals(H1, classify(false,163,80,true));
        assertEquals(H1, classify(false,167,80,true));
        assertEquals(H2, classify(false,168,80,true));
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
                assertEquals(kind == H1 ? STEEL : CAP, at(s,centre,s.halfWidth(),52));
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
        for (TrunkBridgeSpan s : List.of(span(H1,90),span(H2,192),span(H3,72),
                span(R1,105),span(R2,122),span(R3,128))) {
            for (int a=0; a<=s.length(); a++) for (int lat=-s.deckHalfWidth(); lat<=s.deckHalfWidth(); lat++) {
                BridgeMaterial deck = at(s,a,lat,128);
                assertNotNull("deck "+s.kind()+" / "+a+" / "+lat,deck);
                if (Math.abs(lat) == s.deckHalfWidth()) continue;
                if (s.rail() && Math.abs(lat) <= 1) {
                    assertEquals(s.kind() == R3 ? BALLAST : CAP,deck);
                    assertNotNull(kit.get(127));
                }
                if (!s.rail()) assertTrue(deck == WHITE || deck == ASPHALT);
                if (s.kind()==H2 && lat==0 && a>0 && a<s.length() && a%18==0) {
                    for(int y=129; y<132; y++) assertEquals(POST,kit.get(y));
                    assertEquals(ROD,kit.get(132));
                    continue;
                }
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
        for (int len : new int[]{168,181,256}) {
            var s = span(H2,len);
            assertEquals(11,2*s.deckHalfWidth()+1);
            assertEquals(168,s.topY());
            int lights = 0;
            for (int a = 0; a <= len; a++) {
                for(int lat=-9; lat<=9; lat++) if (at(s,a,lat,168)==RED) lights++;
                for(int side : new int[]{-1,1}) {
                    assertEquals(GUARD,at(s,a,5*side,128));
                    assertEquals(a%12==0 ? POLISHED : SLAB,kit.get(129));
                    assertEquals(a%12==0 ? POLISHED : null,kit.get(130));
                }
            }
            assertEquals(4,lights);
            for(int tower=0;tower<2;tower++) {
                int p=s.pierAlong(tower);
                for(int h=5;h<=39;h++) {
                    int side=towerSide(h);
                    for(int lat=-side+1;lat<side;lat++)
                        assertEquals(h==26 || h==37 ? GUARD : null,at(s,p,lat,128+h));
                }
                assertNull(at(s,p,0,91));
                for(int side:new int[]{-1,1}) {
                    assertEquals(STEEL,at(s,p,side*9,62));
                    assertNull(at(s,p+1,side*9,62));
                    assertEquals(GUARD,at(s,p,side*6,128));
                    assertEquals(GLASS,at(s,p,side,167));
                    assertEquals(RED,at(s,p,side,168));
                    for (int dir:new int[]{-1,1}) {
                        int anchors=0;
                        for(int step=2; step<=40; step++)
                            if (at(s,p+dir*step,side*6,130)==CABLE) {
                                assertEquals(10+5*anchors,step);
                                anchors++;
                            }
                        assertEquals(7,anchors);
                    }
                }
            }
            int pier=s.pierAlong(0);
            for (int a=pier+5; a<=len-pier-5; a++) for (int lat=-6; lat<=6; lat++) {
                at(s,a,lat,128);
                for (int y=63; y<123; y++) assertNull(kit.get(y));
            }
        }
    }

    @Test public void staysAreSeparateEvenWithDiagonalNeighbours() {
        assertEquals("minecraft:light_gray_stained_glass_pane",CABLE.state);
        var s=span(H2,168);
        var cells=new java.util.HashSet<Integer>();
        for (int a=0;a<=s.length();a++) for(int lat=-7;lat<=7;lat++) {
            at(s,a,lat,128);
            for (int h=2;h<40;h++) if(kit.get(128+h)==CABLE) cells.add((a<<12)+(lat<<6)+h);
        }
        int chains=0;
        var queue=new java.util.ArrayDeque<Integer>();
        while(!cells.isEmpty()) {
            int first=cells.iterator().next(), length=0;
            cells.remove(first);
            queue.add(first);
            while(!queue.isEmpty()) {
                int v=queue.removeFirst();
                length++;
                for(int da=-1;da<=1;da++) for(int dz=-1;dz<=1;dz++) for(int dh=-1;dh<=1;dh++) {
                    int n=v+(da<<12)+(dz<<6)+dh;
                    if(cells.remove(n)) queue.add(n);
                }
            }
            assertTrue("thin, unbroken stay: "+length,length>=14 && length<=40);
            chains++;
        }
        assertEquals(2*2*2*7,chains);
    }

    @Test public void obliqueStaysNeverShareFacesAndHaveSevenDeckAnchorsPerFan() {
        for(int angle=0;angle<360;angle+=5) {
            int dx=(int)Math.round(183*Math.cos(Math.toRadians(angle)));
            int dz=(int)Math.round(183*Math.sin(Math.toRadians(angle)));
            var s=new TrunkBridgeSpan(-403,-511,-403+dx,-511+dz,128,65,H2);
            checkDrawnStays(s);
        }
        // Real oblique spans where the outermost pane landed in a post or both fans shared a cell.
        checkDrawnStays(new TrunkBridgeSpan(6220,1316,6873,2296,128,65,H2));
        checkDrawnStays(new TrunkBridgeSpan(8674,2930,8779,3561,173,114,H2));
        checkDrawnStays(new TrunkBridgeSpan(7078,8681,7193,8819,178,89,H2));
        checkDrawnStays(new TrunkBridgeSpan(0,0,1476,298,128,65,H2));
        checkDrawnStays(new TrunkBridgeSpan(0,0,134,1640,128,65,H2));
    }

    private void checkDrawnStays(TrunkBridgeSpan s) {
        int dx=s.x1()-s.x0(), dz=s.z1()-s.z0();
        double len=Math.hypot(dx,dz);
        int anchors=0;
        var owners=new java.util.HashMap<Integer,Integer>();
        int index=0;
        for(int tower=0;tower<2;tower++) for(int side:new int[]{-1,1}) for(int dir:new int[]{-1,1}) {
            int p=s.pierAlong(tower);
            for(int k=0;k<7;k++) {
                index++;
                int h=20+3*k, r=side*(towerSide(h)+1), end=p+dir*(10+k*5);
                double x0=Math.round((p*dx-r*dz)/len*65536)/65536.0;
                double z0=Math.round((p*dz+r*dx)/len*65536)/65536.0;
                double ux=Math.round((end*dx-side*6*dz)/len*65536)/65536.0-x0;
                double uz=Math.round((end*dz+side*6*dx)/len*65536)/65536.0-z0;
                int n=Math.max(h-2,(int)Math.ceil(Math.max(Math.abs(ux),Math.abs(uz))));
                for(int t=n;t>=0;t--) {
                    int x=(int)Math.round(x0+ux*t/n), z=(int)Math.round(z0+uz*t/n);
                    int y=h-(int)Math.round((h-2)*t/(double)n);
                    int a=(int)Math.round((x*dx+z*dz)/len);
                    long mask=kit.stayColumn(s,a,x+s.x0(),z+s.z0());
                    int lat=(int)Math.round((z*dx-x*dz)/len);
                    assertTrue((mask&(1L<<y))!=0);
                    kit.draw(s,a,lat,s.deckY(),42,63,0,mask);
                    BridgeMaterial material=kit.get(s.deckY()+y);
                    if(Math.abs(a-p)<=1) {
                        assertTrue(material==GUARD || material==POLISHED);
                        break;
                    }
                    assertEquals(CABLE,material);
                    if(y==2) anchors++;
                    int key=(x<<18)+(z<<6)+y;
                    // Consecutive sub-block samples of the same stay may round to one cell.
                    assertEquals(index,(int)owners.getOrDefault(key,index));
                    owners.put(key,index);
                    for(int delta:new int[]{262144,-262144,64,-64,1,-1})
                        assertEquals(index,(int)owners.getOrDefault(key+delta,index));
                }
            }
        }
        assertEquals(56,anchors);
    }

    @Test public void gorgeRibsAndSpandrelsDoNotTouchTheFloor() {
        for (int kind : new int[]{H3,R3}) {
            var s=span(kind,96);
            for (int a=0;a<=96;a++) {
                assertEquals(s.archY(a),s.archY(96-a));
                assertEquals(kind==H3 ? POLISHED : CAP,at(s,a,3,s.archY(a)));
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

    @Test public void bothSteelTrussesHaveOnlyTheChordAndOneWebInEachPanel() {
        for(int kind:new int[]{R1,R2}) {
            var s=span(kind,144);
            for(int a=0;a<=s.length();a++) for(int lat=-s.halfWidth();lat<=s.halfWidth();lat++) {
                at(s,a,lat,128);
                for (int y=kit.lowY();y<=kit.highY();y++) {
                    var m=kit.get(y);
                    assertTrue(m==null || m==POLISHED || m==CAP || m==WEB);
                }
                int height=7-Math.round(7*(8-Math.abs(8-a%16))/8f);
                for(int h=1;h<=7;h++)
                    assertEquals(Math.abs(lat)==s.deckHalfWidth() && (h==7 || h==height) ? CAP : null,kit.get(128+h));
            }
        }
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
                    if (op[1]==100) ballast[op[0]]=m==(kind==R3 ? BALLAST : CAP);
                    assertFalse(op[1]>100 && op[1]<=106);
                }
            }
            for (int x=1;x<=len;x++) assertTrue(ballast[x]);
            assertTrue(materials.contains(CAP));
            assertTrue(materials.contains(kind==R3 ? STEEL : WEB));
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
                if (protectedLamp && x==48 && y==168 && z==1) return KEEP;
                return y<49 ? NATURAL : y<63 ? FLUID : AIR;
            }
        };
    }

    @Test public void campaignSectionsShareOneRunAndRespectProtectedTowerCells() {
        var line=road(192);
        var p=new RoadParams();
        boolean[] deck=new boolean[193];
        int[] lights={0};
        for(int i=0;i<line.sections(RoadSection.SECTION);i++) {
            assertTrue(RoadSection.ops(line,i,p,water(false),0,(x,y,z,op,lat)->{
                if(op<RoadKind.OP_BRIDGE)return;
                BridgeMaterial material=BridgeMaterial.at(op-RoadKind.OP_BRIDGE);
                if(x>=0&&x<=192&&z==0&&y==128) deck[x]=material==WHITE||material==ASPHALT;
                if(y==168&&material==RED) lights[0]++;
            }));
        }
        for(boolean complete:deck)assertTrue(complete);
        assertEquals(4,lights[0]);
        assertFalse(RoadSection.ops(line,3,p,water(true),0,(x,y,z,op,lat)->fail("partial section")));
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
        var line=road(192);
        var p=new RoadParams();
        p.v9Bridges=false;
        assertFalse(p.copy().v9Bridges);
        int[] oldDeck={0};
        assertTrue(RoadSection.ops(line,3,p,water(true),0,(x,y,z,op,lat)->{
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
        assertEquals(169,TrunkFlightEnvelope.height(guide,40,0,63,63,true));
        assertEquals(129,TrunkFlightEnvelope.height(guide,40,0,63,63,false));
        assertEquals(210,TrunkFlightEnvelope.height(guide,40,0,210,63,true));
        assertEquals(Integer.MIN_VALUE,TrunkFlightEnvelope.height(null,40,0,Integer.MIN_VALUE,63,true));
        assertEquals(168,TrunkFlightEnvelope.ahead(net,40,-160,0,1,640));
        var pos=new Vec3(40,72,-500);
        var goal=new Vec3(40,68,1800);
        assertEquals(71,CampaignCombat.skim(goal,pos,63,50,63,0).y,0);
        assertEquals(194,CampaignCombat.skim(goal,pos,63,50,63,0,net).y,0);
        assertEquals(194,CampaignCombat.skim(new Vec3(40,68,110),new Vec3(40,120,-120),63,50,63,0,net).y,0);
    }
}
