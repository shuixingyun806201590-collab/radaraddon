package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.continent.WonderColumn.Rock;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.Test;

import java.util.Arrays;
import java.util.EnumSet;

import static org.junit.Assert.*;

public class WonderGeologyTest {
    static final ContinentGuide GUIDE = inland();
    static final ZoneDistanceTable TABLE = ZoneDistanceTable.build(GUIDE.polygonX(), GUIDE.polygonZ(), (x,z) -> -2048);
    private static final EnumSet<Rock> RED = EnumSet.of(Rock.RUST,Rock.RED,Rock.OCHRE,Rock.SANDSTONE,Rock.BROWN);
    private static final EnumSet<Rock> GREEN = EnumSet.of(Rock.GRASS,Rock.MOSS,Rock.LICHEN);

    private static ContinentGuide inland() {
        double[] xs={0,4096,4096,0}, zs={0,0,4096,4096};
        float[] coast=new float[256], erosion=new float[256], flat=new float[256];
        Arrays.fill(coast,700);
        Arrays.fill(erosion,.28f);
        return new ContinentGuide(ContinentGuide.VERSION,42,xs,zs,0,0,16,16,256,
                coast,erosion,flat,flat,flat,flat,new float[]{8},new float[]{8},
                new float[]{12},new float[]{80},new int[]{0,1},new ContinentLake[0],ContinentTrunkNet.EMPTY,false);
    }

    static WonderSite danxia() {
        var layout=WonderLayout.forGuide(GUIDE);
        for(int i=0;i<layout.size();i++){
            var site=layout.site(i);
            if(site!=null && site.index()/8==2)return site;
        }
        throw new AssertionError("Missing inland canyon");
    }

    @Test public void danxiaCapsPersistAcrossReliefAndNativeGround() {
        var site=danxia();
        var mesh=new WonderMesh(GUIDE,TABLE);
        var col=new WonderColumn();
        int aprons=0, nativeColumns=0;
        for(double radius:new double[]{.5,.95,1.05})for(int a=0;a<96;a++){
            double phase=a*Math.PI/48;
            int x=site.x()+(int)Math.round(site.radius()*radius*Math.cos(phase));
            int z=site.z()+(int)Math.round(site.radius()*radius*Math.sin(phase));
            col.sample(site,x,z,1);
            int y=Math.max(col.top,74);
            if(col.limit<y || col.waterTop>0)y=col.top;
            int rgb=mesh.colour(x,z,y,1);
            assertNotEquals(0,rgb);
            for(Rock green:GREEN)assertNotEquals(WonderMesh.rgb(green),rgb);
            if(col.top<64 || radius>1){
                double edge=WonderApproach.edge(site,x,z);
                Rock expected=WonderApproach.rock(WonderApproach.stone(2,site,x,y,z,edge));
                assertTrue(RED.contains(expected));
                assertEquals(WonderMesh.rgb(expected),rgb);
                if(radius<1)nativeColumns++;
            }else if(col.apron){
                assertTrue(RED.contains(col.material(col.top)));
                aprons++;
            }
        }
        assertTrue(aprons>0);
        assertTrue(nativeColumns>0);
    }

    @Test public void rockyFamiliesKeepTheirGeologyOnFlatAndExposedSpurs() {
        var col=new WonderColumn();
        for(int id=0;id<64;id++){
            var site=WonderSite.create(id,-600,1729,0x71627654L,.44);
            int family=id/8;
            boolean red=family==2 || id==25 || id==29;
            for(int dx=-240;dx<=240;dx+=19)for(int dz=-240;dz<=240;dz+=17){
                int x=site.x()+dx, z=site.z()+dz;
                col.sample(site,x,z,1);
                if(col.top<64 || family==4 || family==5 || family==7)continue;
                assertFalse(GREEN.contains(col.material(col.top)));
                col.exposure(col.top-5,col.top,col.top,col.top);
                assertFalse(GREEN.contains(col.material(col.top)));
                col.cliff=false;
                col.apron=true;
                col.tint=0;
                Rock deposit=col.material(col.top);
                assertFalse(GREEN.contains(deposit));
                if(red)assertTrue(RED.contains(deposit));
                if(family==1)assertTrue(deposit==Rock.BASALT || deposit==Rock.TUFF || deposit==Rock.SLATE);
            }
        }
    }

    @Test public void forestKarstAndCrystalFloorsStillCarryMoss() {
        var col=new WonderColumn();
        col.top=75;
        col.base=72;
        col.apron=true;
        col.vein=-.5;
        col.fine=.6;
        for(int family:new int[]{4,5,7}){
            col.family=family;
            assertEquals(Rock.MOSS,col.material(col.top));
        }
    }

    @Test public void rejectThinFoundationsAndDistantStartsWhoseEdgeTouchesTheFoot() {
        var layout=WonderLayout.forGuide(GUIDE);
        var s=danxia();
        int x=s.x(),z=s.z(),r=s.radius();
        assertTrue(ContinentPlacementGuards.touchesWonder(layout,new BoundingBox(x,66,z,x+8,68,z+6)));
        assertTrue(ContinentPlacementGuards.touchesWonder(layout,new BoundingBox(x+r+61,90,z,x+r+204,90,z+8)));
        assertFalse(ContinentPlacementGuards.touchesWonder(layout,new BoundingBox(x+r+92,72,z,x+r+104,88,z+6)));
        assertFalse(ContinentPlacementGuards.touchesWonder(layout,new BoundingBox(x+r,72,z+r,x+r+8,88,z+r+8)));
    }
}
