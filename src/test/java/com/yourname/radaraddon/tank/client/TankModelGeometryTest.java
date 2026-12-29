package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.tank.client.TankModels.Mesh;
import com.yourname.radaraddon.tank.client.TankModels.Tube;
import com.yourname.radaraddon.tank.client.TankModels.Vertex;
import java.util.function.ToDoubleFunction;
import org.junit.Test;

import static org.junit.Assert.*;

/** Measure the baked world mesh in pixels, independently of the spec and without loading RenderType. */
public class TankModelGeometryTest {
    private static final double EPS=1e-4;

    @Test public void extensionIsMeasuredFromTheFrontOfTheBlock() {
        for (int c:new int[]{105,120,125}) {
            Tube t=new Tube(c);
            double tip=min(t.barrel,Vertex::z);
            assertEquals(c==105 ? 60 : c==120 ? 84 : 76,-tip-8,EPS);
            double diameter=c==105 ? 3.2 : c==120 ? 3.8 : 4;
            assertEquals(diameter,2*radius(t.barrel,tip+2.3,0),EPS);
            double neck=radius(t.barrel,-19.2,0);
            double middle=radius(t.barrel,-17.35,0);
            double root=radius(t.barrel,-13.4,0);
            assertTrue(root>middle && middle>neck && neck>diameter/2);
            assertTrue(radius(t.cradle,-8.2,0)>root);
        }
    }

    @Test public void distinctExtractorProfilesAndFasteners() {
        Tube light=new Tube(105), heavy=new Tube(120), auto=new Tube(125);
        checkCan(light,4.8,.52,-43.62,-31.62);
        checkCan(heavy,5.8,.84,-56.05,-44.95);
        checkCan(auto,6.2,0,-52.2,-39.6);
        assertEquals(1,groups(light.fasteners));
        assertTrue(max(light.fasteners,Vertex::z)<-41);
        assertEquals(2,groups(heavy.fasteners));
        assertEquals(3.8,2*radius(heavy.extractor,-58.5,0),EPS);
        assertEquals(3.8,2*radius(heavy.extractor,-42.5,0),EPS);
        assertEquals(4,groups(auto.fasteners));
        for (double z:new double[]{-74,-61,-34,-24}) {
            assertEquals(2.34,radius(auto.fasteners,z-.68,0),EPS);
            assertEquals(2.34,radius(auto.fasteners,z+.68,0),EPS);
        }
    }

    @Test public void lowPrismAndCollectorAreSpecificToTheLongGun() {
        Tube t=new Tube(120);
        assertEquals(1.5,max(t.sight,Vertex::x)-min(t.sight,Vertex::x),EPS);
        assertTrue(max(t.sight,Vertex::y)-1.9<=.81);
        assertTrue(max(t.sight,Vertex::z)<-87);
        assertEquals(2.04,radius(t.barrel,-92+2.84,0),EPS);
        assertTrue(max(t.catcher,Vertex::z)>max(t.wedge,Vertex::z)+4);
        assertTrue(max(t.catcher,Vertex::y)<-2);
        for(int c:new int[]{105,125}) {
            Tube other=new Tube(c);
            assertTrue(other.sight.vertices.isEmpty());
            assertTrue(other.catcher.vertices.isEmpty());
        }
    }

    @Test public void breechHasTwinChromedPistonsAndAutoHasHatch() {
        for(int c:new int[]{105,120,125}) {
            Tube t=new Tube(c);
            for(int sign:new int[]{-1,1})
                assertTrue(t.slide.vertices.stream().anyMatch(v ->
                        v.x()*sign>3 && v.y()>2 && v.z()>7 && (int)(v.u()*4)==2 && (int)(v.v()*4)==1));
            assertEquals(c==125,!t.window.vertices.isEmpty());
            if(c==125) assertTrue(min(t.window,Vertex::z)>max(t.wedge,Vertex::z));
            for(Mesh m:new Mesh[]{t.barrel,t.cradle,t.shield,t.slide,t.window,t.wedge}) {
                assertEquals(0,m.vertices.size()%4);
                for(Vertex v:m.vertices)
                    assertEquals(1,v.nx()*v.nx()+v.ny()*v.ny()+v.nz()*v.nz(),EPS);
            }
        }
    }

    private static void checkCan(Tube t,double diameter,double rise,double start,double stop) {
        for(double z:new double[]{start,stop}) {
            assertEquals(diameter,2*radius(t.extractor,z,rise),EPS);
            var ys=t.extractor.vertices.stream().filter(v->Math.abs(v.z()-z)<EPS)
                    .mapToDouble(Vertex::y).summaryStatistics();
            assertEquals(rise,(ys.getMax()+ys.getMin())/2,EPS);
        }
    }

    private static int groups(Mesh m) {
        int count=0;
        double previous=Double.NEGATIVE_INFINITY;
        for(double z:m.vertices.stream().mapToDouble(Vertex::z).sorted().toArray()) {
            if(z-previous>2) count++;
            previous=z;
        }
        return count;
    }

    private static double radius(Mesh m,double z,double y) {
        return m.vertices.stream().filter(v->Math.abs(v.z()-z)<EPS)
                .mapToDouble(v->Math.hypot(v.x(),v.y()-y)).max().orElseThrow();
    }
    private static double min(Mesh m,ToDoubleFunction<Vertex> axis) {
        return m.vertices.stream().mapToDouble(axis).min().orElseThrow();
    }
    private static double max(Mesh m,ToDoubleFunction<Vertex> axis) {
        return m.vertices.stream().mapToDouble(axis).max().orElseThrow();
    }
}
