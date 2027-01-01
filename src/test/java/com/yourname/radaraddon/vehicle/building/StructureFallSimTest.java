package com.yourname.radaraddon.vehicle.building;

import java.util.HashSet;
import org.junit.Test;
import static org.junit.Assert.*;

public class StructureFallSimTest {
    private static StructureFallSim body(int width,int height,int length) {
        int[] cells=new int[3*width*height*length];
        int i=0;
        for(int x=0;x<width;x++) for(int y=0;y<height;y++) for(int z=0;z<length;z++) {
            cells[i++]=x; cells[i++]=y; cells[i++]=z;
        }
        var sim=new StructureFallSim(cells,-1,0,length*.5);
        cells[0]=10000;
        return sim;
    }

    @Test public void tallWallPivotsOutwardWithoutTouchingItsOwnHinge() {
        var sim=body(1,10,6);
        assertEquals(StructureFallSim.TOPPLE,sim.mode);
        assertEquals(1,sim.dirX,0);
        assertEquals(1,sim.pivotX,0);
        assertEquals(0,sim.pivotY,0);
        double[] p=sim.at(54,0,new double[3]);
        assertArrayEquals(new double[]{.5,9.5,.5},p,1e-9);
        sim.at(54,12,p);
        assertTrue(p[0]>.5);
        assertEquals(-1,sim.landing(0,1,(x,y,z)->y<=0),0);
        assertEquals(-1,sim.landing(0,sim.fallTicks(),(x,y,z)->false),0);
        double landed=sim.landing(0,sim.fallTicks(),(x,y,z)->y<=0);
        assertTrue(landed>10 && landed<sim.fallTicks());
        assertEquals(Math.PI/2,sim.thetaAt(landed),.002);
    }

    @Test public void slabFreeFallAndThinFloorContactDoNotTunnel() {
        var sim=body(12,1,12);
        assertEquals(StructureFallSim.DROP,sim.mode);
        assertEquals(-.5*9.81,sim.dropAt(20),1e-9);
        assertEquals(StructureFallSim.SAMPLE_MAX,sim.sampleCount());
        var seen=new HashSet<Integer>();
        for(int i=0;i<sim.sampleCount();i++) {
            assertTrue(sim.sample(i)>=0 && sim.sample(i)<sim.size());
            assertTrue(seen.add(sim.sample(i)));
        }
        StructureContact floor=(x,y,z)->y<=-80 && y>-81;
        double tick=sim.landing(0,sim.fallTicks(),floor);
        assertTrue(tick>79 && tick<81);
        assertEquals(tick,sim.landing(Math.floor(tick),Math.ceil(tick),floor),.001);
        assertEquals(-1,sim.landing(0,tick-.01,floor),0);
        assertTrue(sim.thetaAt(tick)>0 && sim.thetaAt(tick)<.2);
    }

    @Test public void contactProbesFollowTheRotatedLowerEdgeRatherThanTheCellCenter() {
        int[] cells={-2,2,0, -2,3,0, -2,4,0, -2,5,0, -2,6,0, -2,7,0};
        for (var sim:new StructureFallSim[]{new StructureFallSim(cells,-6,1,.5),
                new StructureFallSim(cells,-1.5,1,10)}) {
            int[] samples={0};
            double t=7.0001;
            double[] edge=new double[3];
            assertEquals(-1,sim.landing(7,t,(x,y,z)->{
                for (int j=0;j<sim.sampleCount();j++) {
                    int i=sim.sample(j)*3;
                    sim.transform(cells[i]+.5+.5*sim.dirX,cells[i+1],cells[i+2]+.5+.5*sim.dirZ,t,edge);
                    if (Math.abs(edge[0]-x)<1e-6 && Math.abs(edge[1]-y)<1e-6 && Math.abs(edge[2]-z)<1e-6) {
                        samples[0]++;
                        return false;
                    }
                }
                throw new AssertionError("probe outside the rotated lower edge");
            }),0);
            assertTrue(samples[0]>0);
        }
    }

    @Test public void posesAreRigidMonotonicAndFiniteForBothModes() {
        for (var sim:new StructureFallSim[]{body(1,18,8),body(10,1,8)}) {
            double angle=0,drop=0,initial=0;
            double[] a=new double[3],b=new double[3];
            for (double t=0;t<=sim.fallTicks();t+=.25) {
                assertTrue(sim.thetaAt(t)>=angle && sim.dropAt(t)<=drop);
                angle=sim.thetaAt(t);drop=sim.dropAt(t);
                assertTrue(Double.isFinite(angle) && Double.isFinite(drop));
                sim.at(0,t,a);sim.at(sim.size()-1,t,b);
                double d=Math.hypot(Math.hypot(a[0]-b[0],a[1]-b[1]),a[2]-b[2]);
                if (t==0) initial=d;
                assertEquals(initial,d,1e-8);
            }
        }
    }
}
