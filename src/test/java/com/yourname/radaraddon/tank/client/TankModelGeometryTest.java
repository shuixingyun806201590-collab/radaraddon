package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.tank.client.TankModels.Mesh;
import com.yourname.radaraddon.tank.client.TankModels.Tube;
import com.yourname.radaraddon.tank.client.TankModels.Vertex;
import com.yourname.radaraddon.tank.TankGunSpec;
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
            assertEquals(c==105 ? 5.2 : c==120 ? 6.0 : 6.4,(-tip-8)/16,EPS);
            assertEquals(TankGunSpec.of(c).muzzleOffset(),-tip/16,EPS);
            double diameter=c==105 ? 2.88 : c==120 ? 3.42 : 3.6;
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
        checkCan(light,4.8,.52,-51.56,-39.56);
        checkCan(heavy,5.8,.84,-56.75,-45.65);
        checkCan(auto,6.2,0,-60.38,-47.78);
        assertEquals(1,groups(light.fasteners));
        assertTrue(max(light.fasteners,Vertex::z)<-49);
        assertEquals(2,groups(heavy.fasteners));
        assertEquals(3.42,2*radius(heavy.extractor,-59.2,0),EPS);
        assertEquals(3.42,2*radius(heavy.extractor,-43.2,0),EPS);
        assertEquals(4,groups(auto.fasteners));
        for (double z:new double[]{-90.993333,-75.686667,-38.593333,-29.406667}) {
            assertEquals(2.14,radius(auto.fasteners,z-.68,0),EPS);
            assertEquals(2.14,radius(auto.fasteners,z+.68,0),EPS);
        }
    }

    @Test public void lowPrismAndCollectorAreSpecificToTheLongGun() {
        Tube t=new Tube(120);
        assertEquals(1.5,max(t.sight,Vertex::x)-min(t.sight,Vertex::x),EPS);
        assertTrue(max(t.sight,Vertex::y)-1.71<=.81);
        assertTrue(max(t.sight,Vertex::z)<-99);
        assertEquals(1.85,radius(t.barrel,-104+2.84,0),EPS);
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

    @Test public void recoilGearIsExposedOnBothSidesForTheEntireStroke() {
        for(int c:new int[]{105,120,125}) {
            Tube t=new Tube(c);
            double y=c==105 ? 3.84 : 4.38;
            for(int sign:new int[]{-1,1}) {
                for(double travel:new double[]{0,16*TankGunSpec.of(c).recoilTravel()}) {
                    // Look in from each side. Check the OUTERMOST face, not the presence of
                    // a cylinder which might be completely hidden by the trunnion cheeks.
                    assertEquals(5,sideMaterial(t,y,.5,sign,travel));
                    assertEquals(5,sideMaterial(t,y,3,sign,travel));
                    assertEquals(6,sideMaterial(t,y,5.4,sign,travel));
                    assertEquals(6,sideMaterial(t,y,9.42+travel,sign,travel));
                }
            }
            assertFalse(t.slide.vertices.stream().anyMatch(v->v.z()>5.26 &&
                    (material(v)==0 || material(v)==2 || material(v)==13)));
            assertTrue(t.wedge.vertices.stream().anyMatch(v->material(v)==5 && v.nz()>.99 && v.z()>10));
        }
    }

    @Test public void plateDensityOnAllEdgesAndDiagonals() {
        for(int c:new int[]{105,120,125}) {
            Tube t=new Tube(c);
            var stats=new java.util.DoubleSummaryStatistics();
            int faces=0;
            for(Mesh m:new Mesh[]{t.barrel,t.cradle,t.shield,t.slide,t.window,t.wedge}) {
                for(int k=0;k<m.vertices.size();k+=4) {
                    faces++;
                    for(int i=k;i<k+4;i++) for(int j=i+1;j<k+4;j++) {
                        Vertex a=m.vertices.get(i),b=m.vertices.get(j);
                        assertEquals("swatch "+c+" face "+faces,material(a),material(b));
                        double span=Math.hypot(Math.hypot(a.x()-b.x(),a.y()-b.y()),a.z()-b.z())/16;
                        double pixels=64*Math.hypot(a.u()-b.u(),a.v()-b.v());
                        if(span==0) assertEquals(0,pixels,EPS);
                        else stats.accept(pixels/span);
                    }
                }
            }
            System.out.printf("tank_%d %d faces %.4f..%.4f texels/block%n",c,faces,stats.getMin(),stats.getMax());
            assertTrue(stats.toString(),stats.getMin()>=13.5 && stats.getMax()<=18.5);
        }
    }

    private static int material(Vertex v) {
        return (int)(v.u()*4)+4*(int)(v.v()*4);
    }

    /** Ray at the cylinder centreline through the flat +/-X side facets of the baked mesh. */
    private static int sideMaterial(Tube t,double y,double z,int sign,double travel) {
        double outside=0;
        int result=-1;
        for(Mesh m:new Mesh[]{t.shield,t.cradle,t.slide}) {
            double localZ=m==t.slide ? z-travel : z;
            for(int i=0;i<m.vertices.size();i+=4) {
                Vertex v=m.vertices.get(i);
                if(v.nx()*sign<.999 || v.x()*sign<=outside) continue;
                Vertex opposite=m.vertices.get(i+2);
                if((y-v.y())*(y-opposite.y())>0 || (localZ-v.z())*(localZ-opposite.z())>0) continue;
                outside=v.x()*sign;
                result=material(v);
            }
        }
        return result;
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
