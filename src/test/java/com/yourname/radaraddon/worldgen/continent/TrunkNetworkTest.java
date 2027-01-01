package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.road.*;
import java.io.*;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class TrunkNetworkTest {
    static ContinentGuide flat(ContinentTrunkNet net) {
        double[] xs={-512,512,512,-512},zs={-512,-512,512,512};
        float[] dry=new float[16],zero=new float[16];
        Arrays.fill(dry,500);
        return new ContinentGuide(9,42,xs,zs,-512,-512,4,4,256,dry,zero,zero,zero,zero,zero,
                new float[0],new float[0],new float[0],new float[0],new int[]{0},new ContinentLake[0],net,false);
    }

    private static byte[] bytes(ContinentGuide g) throws IOException {
        var bytes=new ByteArrayOutputStream();
        g.write(new DataOutputStream(bytes));
        return bytes.toByteArray();
    }
    private static ContinentGuide load(byte[] data) throws IOException {
        return ContinentGuide.read(new DataInputStream(new ByteArrayInputStream(data)));
    }

    @Test public void existingOceanSaveIsNotUpgradedImplicitly() throws IOException {
        byte[] before=bytes(flat(null));
        var old=load(before);
        assertFalse(old.v9());
        assertTrue(old.trunks().lines().isEmpty());
        assertArrayEquals(before,bytes(old));
        assertTrue(ContinentGuide.readable(9));
        assertFalse(ContinentGuide.readable(10));
    }

    @Test public void connectedGradedRingAndImmutableReplay() throws IOException {
        double[] x={-11000,11000,11000,-11000},z={-11000,-11000,11000,11000};
        var stage=ContinentGuideBuilder.build(42,x,z);
        int[] top=new int[stage.riverCells()];
        Arrays.fill(top,70);
        var g=stage.finish(top);
        long begin=System.nanoTime();
        var net=TrunkPlanner.plan(g);
        long ms=(System.nanoTime()-begin)/1_000_000;
        assertEquals(g.trunks().lines(),net.lines());
        assertEquals(6,net.bridges().stream().map(TrunkBridgeSpan::kind).distinct().count());
        var raw=bytes(g);
        var reloaded=load(raw);
        assertTrue(reloaded.v9());
        assertEquals(net.lines(),reloaded.trunks().lines());
        assertArrayEquals(raw,bytes(reloaded));
        assertThrows(EOFException.class,()->load(Arrays.copyOf(raw,raw.length-1)));
        assertFalse(load(bytes(flat(null))).v9());
        assertThrows(UnsupportedOperationException.class,()->net.lines().clear());
        int checks=0;
        TrunkSegment last=null;
        var wonders=WonderLayout.forGuide(g);
        for(var s:net.lines()) {
            if(s.station()!=0) {
                assertEquals(last.x1(),s.x0());assertEquals(last.z1(),s.z0());
                assertEquals(last.y1(),s.y0());
            }
            last=s;
            int n=(int)Math.ceil(Math.hypot(s.x1()-s.x0(),s.z1()-s.z0()));
            if(s.span()!=null) {
                assertEquals(s.y0(),s.y1());
                if(s.span().kind()==TrunkBridgeSpan.H2) assertTrue(s.y0()-3-63>=60);
            }
            for(int i=0;i<=n;i++) {
                int u=s.x0()+(s.x1()-s.x0())*i/n,v=s.z0()+(s.z1()-s.z0())*i/n;
                assertTrue(net.reserved(u,v,0));
                assertNull(wonders.at(u,v,5));
                if(!s.rail())continue;
                var road=net.nearest(u,v,10,false);
                if(road!=null) {
                    assertTrue(s.height(u,v)-road.height(u,v)>=8);
                    checks++;
                }
            }
        }
        assertTrue(checks>0);
        var graph=TrunkRoadGraph.build(g,List.of(),new int[0]);
        assertTrue(graph.edges.size()>=graph.vertices.size());
        Set<Integer> connected=new HashSet<>();
        connected.add(graph.edges.get(0).a);
        for(int i=0;i<graph.vertices.size();i++)for(var e:graph.edges)
            if(connected.contains(e.a)||connected.contains(e.b)){connected.add(e.a);connected.add(e.b);}
        assertEquals(graph.vertices.size(),connected.size());
        assertEquals(graph.edges.size(),RoadSerial.fromBytes(RoadSerial.toBytes(graph)).edges.size());
        System.out.printf("V9 net=%d ms segments=%d spans=%d clearance=%d graph=%d/%d%n",
                ms,net.lines().size(),net.bridges().size(),checks,graph.vertices.size(),graph.edges.size());
    }

    @Test public void archRequiresTwoDryValleysAndShortTrussDoesNotRaiseAnEstuary() {
        int[] x={0,32,64,96,128,160},z=new int[x.length],top={77,111,78,81,119,77};
        var route=new TrunkRoute(0,1,x,z,top.clone(),0,1);
        assertTrue(route.dryChord(1,new int[5]));
        assertFalse(route.dryChord(1,new int[]{0,0,70,0,0}));
        assertFalse(route.surveyArch(1,top,(u,v)->110));
        assertTrue(route.surveyArch(1,top,(u,v)->u==32?124:u==128?117:77));
        var lines=new ArrayList<TrunkSegment>();
        route.emit(lines,null);
        assertEquals(TrunkBridgeSpan.H3,lines.get(1).span().kind());
        assertEquals(124,lines.get(1).y0());
        var shortRiver=new TrunkRoute(0,1,x,z,new int[]{70,70,70,70,70,70},0,1);
        var g=flat(ContinentTrunkNet.EMPTY);
        assertTrue(shortRiver.crossings(new int[]{0,64,64,64,0},new int[5],new boolean[5],WonderLayout.forGuide(g)));
        lines.clear();
        shortRiver.emit(lines,null);
        assertEquals(TrunkBridgeSpan.H1,lines.get(1).span().kind());
        assertEquals(74,lines.get(1).y0());
    }

    @Test public void teeHeightAndRailVeto() {
        var s=new TrunkSegment(-220,0,220,0,71,71,0,false,null);
        var rail=new TrunkSegment(-220,18,220,18,71,71,0,true,null);
        var g=flat(new ContinentTrunkNet(List.of(s,rail)));
        var sites=List.of(new RoadVertex(1,10,-160,RoadVertex.CITY),new RoadVertex(2,10,160,RoadVertex.DEPOT),
                new RoadVertex(3,18,-75,RoadVertex.CITY));
        var graph=TrunkRoadGraph.build(g,sites,new int[]{68,69,71});
        assertEquals(3,graph.edges.size());
        var tee=graph.edge(TrunkRoadGraph.SPUR+1);
        assertEquals(72,tee.py[1]);
        assertEquals(0,tee.pz[tee.points()-1]);
        var line=RoadCenterline.build(tee,new RoadParams());
        for(int i=line.n-8;i<line.n;i++)assertEquals(72,line.y[i]);
        assertEquals(2,graph.edges.stream().filter(e->e.state==RoadEdge.BUILT).count());
        assertEquals(3,graph.edges.stream().filter(e->e.a==tee.b||e.b==tee.b).count());
        assertNull(graph.edge(TrunkRoadGraph.SPUR+2));
        assertNull(graph.edge(TrunkRoadGraph.SPUR+3));
        assertEquals(71,ContinentShaping.trunkTop(g,10,0,50),0);
        assertEquals(50,ContinentShaping.trunkTop(g,10,-32,50),0);
    }
}
