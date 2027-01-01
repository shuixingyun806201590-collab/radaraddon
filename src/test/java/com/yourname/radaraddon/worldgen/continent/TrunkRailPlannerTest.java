package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.campaign.rail.RailBuild;
import com.yourname.radaraddon.campaign.rail.RailGeom;
import com.yourname.radaraddon.campaign.rail.RailJunction;
import com.yourname.radaraddon.campaign.rail.TrunkRailPlanner;
import org.junit.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static java.lang.Math.*;
import static org.junit.Assert.*;

/** Reconstruct the graph from the blocks and both curve ports, without using the planner's predecessor chain. */
public class TrunkRailPlannerTest {
    private static TrunkSegment line(int x,int z,int u,int v,int y,int end) {
        return new TrunkSegment(x,z,u,v,y,end,0,true,null,TrunkSegment.RAIL);
    }

    @Test public void everyCompassDirectionUsesOneBlockPerStepAndNoFakeStairs() {
        for(int h=0;h<8;h++) {
            int x=RailGeom.DX[h],z=RailGeom.DZ[h];
            var b=new Audit(List.of(line(0,0,x*69,z*69,72,72))).verify(1,2).build;
            assertEquals(70,b.track.size());
            assertTrue(b.curves.isEmpty());
            for(int i=0;i<70;i++)
                assertArrayEquals(new int[]{i*x,73,i*z,h,0,RailJunction.axes(RailGeom.shape(h))},b.track.get(i));
        }
    }

    @Test public void shallowTwoHundredBlockLinesKeepStraightTrackBetweenLongShifts() {
        // Increasing drift leaves progressively less room for adjacent straight blocks.
        for(int[] limit:new int[][]{{3,5,45},{6,7,20},{9,8,10},{12,8,5}}) {
            double angle=toRadians(limit[0]);
            int x=(int)round(200*cos(angle)),z=(int)round(200*sin(angle));
            new Audit(List.of(line(0,0,x,z,72,72))).verify(1,2)
                    .checkShallowLine(limit[0]+" degrees",limit[1],limit[2]);
        }
    }

    @Test public void aRoundedGentleArcDoesNotChaseAlternatingSurveyErrors() {
        for(int sign:new int[]{-1,1}) {
            var route=new ArrayList<TrunkSegment>();
            int z=0;
            for(int x=30;x<=240;x+=30) {
                int next=sign*((int)round(x*x/10000.0)+(x%60==0?-1:1));
                route.add(line(x-30,z,x,next,72,72));
                z=next;
            }
            new Audit(route).verify(1,2).checkShallowLine("rounded arc "+sign,5,45);
        }
    }

    @Test public void aContinuousStraightGradeUsesOneRampInEitherDirection() {
        for(int h=0;h<8;h++) for(int sign:new int[]{-1,1}) {
            for(int[] profile:new int[][]{{24,2},{28,3},{31,4}}) {
                int n=(int)round(profile[0]/RailGeom.stepLength(h)),dy=sign*profile[1];
                var grade=line(0,0,n*RailGeom.DX[h],n*RailGeom.DZ[h],72,72+dy);
                var a=new Audit(List.of(grade)).verify(1,2);
                assertEquals(grade.toString(),1,a.build.curves.size());
                assertEquals(1,a.build.ramps);
                var c=a.build.curves.get(0);
                assertEquals(1,c[16],0);
                assertEquals(dy,c[4]-c[1],0);
                assertEquals(h,a.heading(c[12],c[13]));
            }
        }
    }

    @Test public void aBendOnAnObliqueGradeSeparatesRampsFromLevelBends() {
        var a=new Audit(List.of(line(-64,0,0,0,70,72),line(0,0,0,64,72,72),
                line(0,64,24,120,72,74),line(24,120,56,160,74,72))).verify(1,2);
        assertTrue(a.build.ramps>=3);
        assertTrue(a.build.bends>=1);
        assertTrue(a.build.shifts>=1);
    }

    @Test public void skewBridgeFollowsTheActualDeckBetweenApproaches() {
        var span=new TrunkBridgeSpan(0,0,-101,200,87,32,TrunkBridgeSpan.R2);
        var bridge=new TrunkSegment(0,0,-101,200,87,87,64,true,span,TrunkSegment.RAIL);
        var a=new Audit(List.of(line(28,-57,0,0,85,87),bridge,line(-101,200,-129,257,87,85))).verify(1,2);
        assertTrue(a.bridgeOffset>0 && a.bridgeOffset<=1);
    }

    @Test public void twoIndependentAxesCrossAndATangentBranchSharesItsActualMainlinePort() {
        var horizontal=line(-64,0,0,0,72,72);
        var other=line(0,0,72,0,72,72);
        var branch=line(0,0,90,-16,72,73);
        var cross=line(-32,-30,-32,30,72,72);
        var a=new Audit(List.of(horizontal,other,branch,cross)).verify(2,5);
        assertEquals(1,a.build.crossings);
        assertEquals("cr_o",RailJunction.shape(a.blocks.get(new Pos(-32,73,0))[5]));
        assertEquals(1,a.switches);
    }

    @Test public void impossibleInclineNeverPublishesAFinishedLine() {
        var net=new ContinentTrunkNet(List.of(line(0,0,6,0,72,76)));
        RailBuild b=TrunkRailPlanner.plan(net);
        assertFalse(b.reached);
        assertFalse(b.log.isEmpty());
    }

    @Test public void seedTwoAndFiveSuccessiveTwoBlockGradesKeepRoomForChangesOfHeading() {
        for(int sign:new int[]{-1,1}) {
            var route=new ArrayList<TrunkSegment>();
            for(int i=0;i<8;i++) route.add(line(1659-8*i,-6272+30*i,1651-8*i,-6242+30*i,
                    80+2*i*sign,80+2*(i+1)*sign));
            var a=new Audit(route).verify(1,2);
            assertTrue(a.build.ramps>0);
        }
    }

    @Test public void seedZeroReverseTapCannotBeSkippedByALongMainlineCurve() {
        var route=List.of(line(2620,-2996,2591,-3011,98,98),line(2591,-3011,2563,-3025,98,98),
                line(2563,-3025,2535,-3040,98,98),line(2535,-3040,2506,-3054,98,98),
                line(2563,-3025,2584,-3006,98,98),line(2584,-3006,2605,-2987,98,98),
                line(2605,-2987,2625,-2967,98,98));
        var a=new Audit(route).verify(1,3);
        assertEquals(1,a.switches);
    }

    private record Pos(int x,int y,int z) {}
    private record Axis(Pos p,int mask) {}
    private static final class Audit {
        final ContinentTrunkNet net;
        final RailBuild build;
        final Map<Pos,int[]> blocks=new HashMap<>();
        final Map<Axis,Set<Axis>> graph=new HashMap<>();
        final Map<Axis,int[]> ports=new HashMap<>();
        int switches;
        double adjacentLength;
        double bridgeOffset,maxOffset,endpointOffset,peakGrade,minRadius=Double.POSITIVE_INFINITY;

        Audit(List<TrunkSegment> lines) {
            net=new ContinentTrunkNet(lines);
            build=TrunkRailPlanner.plan(net);
            assertTrue(build.log.toString(),build.reached);
        }

        Audit verify(int components,int leaves) {
            for(int[] t:build.track) {
                Pos p=new Pos(t[0],t[1],t[2]);
                assertNull(blocks.put(p,t));
                assertFalse(RailJunction.shape(t[5]).isEmpty());
                TrunkSegment s=net.nearest(t[0],t[2],6,true);
                assertNotNull(s);
                assertEquals(s.height(t[0],t[2])+1,t[1]);
                double d=sqrt(s.distance2(t[0],t[2]));
                assertTrue(d<3.5);
                assertTrue("track outside ballast "+p,d<=(s.span()==null?2:1)+1e-6);
                endpointOffset=max(endpointOffset,d);
                if(s.span()!=null) bridgeOffset=max(bridgeOffset,d);
                for(int mask=1;mask<=8;mask<<=1) if((t[5]&mask)!=0) {
                    Axis axis=new Axis(p,mask);
                    graph.put(axis,new HashSet<>());
                    ports.put(axis,new int[2]);
                }
            }
            for(var a:graph.keySet()) for(int h=0;h<4;h++) {
                if(RailJunction.axes(RailGeom.shape(h))!=a.mask) continue;
                var b=new Axis(new Pos(a.p.x+RailGeom.DX[h],a.p.y,a.p.z+RailGeom.DZ[h]),a.mask);
                if(graph.containsKey(b)) {
                    connect(a,h,b,h+4);
                    adjacentLength+=RailGeom.stepLength(h);
                }
            }
            for(double[] c:build.curves) {
                int a=heading(c[12],c[13]),b=heading(c[14],c[15]);
                connect(end(c,0,a),a,end(c,3,b),b);
                checkCurve(c);
            }
            // The physical anchors above are stricter than points between them.
            assertTrue("bridge curve offset "+bridgeOffset,bridgeOffset<=1+1./16);
            assertTrue(maxOffset<3.5);
            Set<Axis> unseen=new HashSet<>(graph.keySet());
            int groups=0,tips=0;
            for(var a:graph.keySet()) {
                var ends=ports.get(a);
                if(ends[0]+ends[1]==1) tips++;
                else {
                    assertTrue("both ports required at "+a,ends[0]>0 && ends[1]>0);
                    if(ends[0]+ends[1]>2) switches++;
                }
                if(!unseen.remove(a)) continue;
                groups++;
                var queue=new ArrayDeque<Axis>();
                queue.add(a);
                while(!queue.isEmpty()) for(var next:graph.get(queue.remove())) if(unseen.remove(next)) queue.add(next);
            }
            assertEquals(components,groups);
            assertEquals(leaves,tips);
            return this;
        }

        // Only near-axis, level routes away from bridges and turnouts have this much freedom.
        void checkShallowLine(String label,int maxCurves,int minStraightPercent) {
            assertTrue(label+" endpoint "+endpointOffset,endpointOffset<=2);
            assertTrue(label+" curve "+maxOffset,maxOffset<=2);
            assertTrue(label+" radius "+minRadius,minRadius>=12);
            assertTrue(label,build.shifts>0);
            double last=0;
            for(double[] c:build.curves) {
                if(c[16]==0) last=0;
                if(c[16]!=2) continue;
                // Measure from block centre to block centre, including the two half-block ends.
                double x=c[3]-c[0],z=c[5]-c[2];
                double run=x*c[12]+z*c[13],off=z*c[12]-x*c[13];
                assertTrue(label+" short shift "+run,run+1e-8>=max(12,2*abs(off)+1));
                assertTrue(label+" reversed shift at "+c[0]+","+c[2],last*off>=0);
                last=off;
            }
            assertTrue(label+" curves "+build.curves.size(),build.curves.size()<=maxCurves);
            double percent=100*adjacentLength/build.length;
            assertTrue(label+" straight % "+percent,percent>=minStraightPercent);
        }

        int heading(double x,double z) {
            int h=RailGeom.heading((int)round(x),(int)round(z));
            assertEquals(RailGeom.DX[h]/RailGeom.stepLength(h),x,1e-9);
            assertEquals(RailGeom.DZ[h]/RailGeom.stepLength(h),z,1e-9);
            return h;
        }

        Axis end(double[] c,int i,int h) {
            var p=new Pos((int)c[i],(int)c[i+1],(int)c[i+2]);
            assertNotNull(blocks.get(p));
            assertEquals(1,blocks.get(p)[4]);
            assertEquals(p.x+.5+.5*RailGeom.DX[h],c[6+i],0);
            assertEquals(p.y,c[7+i],0);
            assertEquals(p.z+.5+.5*RailGeom.DZ[h],c[8+i],0);
            return new Axis(p,RailJunction.axes(RailGeom.shape(h)));
        }

        void connect(Axis a,int ha,Axis b,int hb) {
            assertTrue(graph.get(a).add(b));
            assertTrue(graph.get(b).add(a));
            ports.get(a)[ha/4]++;
            ports.get(b)[hb/4]++;
        }

        void checkCurve(double[] c) {
            double dy=abs(c[1]-c[4]),x=c[9]-c[6],z=c[11]-c[8];
            assertTrue(hypot(hypot(c[0]-c[3],c[2]-c[5]),dy)<=32);
            double run=x*c[12]+z*c[13],off=abs(x*c[13]-z*c[12]);
            double cross=c[13]*c[14]-c[12]*c[15];
            assertTrue("both end axes must point into the curve",run>0 && x*c[14]+z*c[15]<0);
            if(c[16]==0) {
                assertTrue(dy<=1);
                double dot=-c[12]*c[14]-c[13]*c[15];
                assertTrue(abs(dot)<1e-8 || abs(dot-sqrt(.5))<1e-8);
                double u=(z*c[14]-x*c[15])/cross,v=(z*c[12]-x*c[13])/cross;
                assertTrue(min(u,v)>=(abs(dot)<1e-8?7.1:3.35));
            } else {
                assertEquals(0,cross,1e-9);
                if(c[16]==1) {
                    assertEquals(0,off,1e-8);
                    assertTrue(dy>0 && run>=max(6,dy*(dy<4?4:3)));
                } else {
                    assertEquals(0,dy,0);
                    assertTrue(off>0 && run+1e-8>=max(3,2*off));
                    double len=(c[3]-c[0])*c[12]+(c[5]-c[2])*c[13];
                    assertTrue(len>=12 && len+1e-8>=2*off+1);
                }
            }
            var samples=RailGeom.sample(c[6],c[7],c[8],c[9],c[10],c[11],c[12],c[13],c[14],c[15],.10);
            for(int i=0;i<samples.length;i++) {
                double[] p=samples[i];
                var s=net.nearest((int)floor(p[0]),(int)floor(p[2]),6,true);
                assertNotNull(s);
                double d=sqrt(s.distance2(p[0]-.5,p[2]-.5));
                maxOffset=max(maxOffset,d);
                if(s.span()!=null) bridgeOffset=max(bridgeOffset,d);
                if(i==0) continue;
                var q=samples[i-1];
                double u=p[0]-q[0],v=p[2]-q[2],len=hypot(u,v);
                peakGrade=max(peakGrade,abs(p[1]-q[1])/len);
                if(i<2) continue;
                var r=samples[i-2];
                double w=q[0]-r[0],h=q[2]-r[2],area=abs(u*h-v*w);
                if(area>1e-12) minRadius=min(minRadius,len*hypot(w,h)*hypot(u+w,v+h)/(2*area));
            }
            assertTrue(minRadius>=3.99);
            assertTrue(peakGrade<.26);
        }
    }

    /** Optional replay on an exported review network. Does not read a world or need a client. */
    public static void main(String[] args) throws IOException {
        if(args.length==0) {
            for(int seed=0;seed<9;seed++) {
                double r=11000;
                var stage=ContinentGuideBuilder.build(seed,new double[]{-r,r,r,-r},new double[]{-r,-r,r,r});
                int[] tops=new int[stage.riverCells()];
                Arrays.fill(tops,70);
                var guide=stage.finish(tops);
                var net=guide.trunks().lines().isEmpty()?TrunkPlanner.plan(guide):guide.trunks();
                var rail=net.lines().stream().filter(TrunkSegment::rail).toList();
                int routes=(int)rail.stream().filter(s->s.station()==0).count();
                assertTrue(routes>0);
                var a=new Audit(rail).verify(1,routes+1);
                System.out.printf(Locale.ROOT,"seed=%d segments=%d blocks=%d switches=%d offsets=%.4f/%.4f/%.4f " +
                        "minRadius=%.4f peak=%.5f%n",seed,rail.size(),a.build.track.size(),a.switches,
                        a.endpointOffset,a.maxOffset,a.bridgeOffset,a.minRadius,a.peakGrade);
            }
            return;
        }
        var lines=new ArrayList<TrunkSegment>();
        for(String row:Files.readAllLines(Path.of(args[0]))) {
            if(row.startsWith("x,")) continue;
            int[] t=Arrays.stream(row.split(",")).mapToInt(Integer::parseInt).toArray();
            if(t[6]!=TrunkSegment.RAIL) continue;
            var span=t[8]==0?null:new TrunkBridgeSpan(t[0],t[1],t[2],t[3],t[4],30,t[8]);
            lines.add(new TrunkSegment(t[0],t[1],t[2],t[3],t[4],t[5],t[7],true,span,TrunkSegment.RAIL));
        }
        var a=new Audit(lines).verify(1,4);
        var b=a.build;
        assertEquals(2,a.switches);
        System.out.printf(Locale.ROOT,"segments=%d blocks=%d curves=%d switches=%d endpoints=%.4f " +
                        "lateral=%.4f bridge=%.4f minRadius=%.4f grade=%.5f peak=%.5f%n",
                lines.size(),b.track.size(),b.curves.size(),a.switches,a.endpointOffset,a.maxOffset,
                a.bridgeOffset,a.minRadius,b.worstGrade,a.peakGrade);
    }
}
