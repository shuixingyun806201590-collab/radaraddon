package com.yourname.radaraddon.campaign.siege;

import java.util.ArrayList;
import org.junit.Test;

import static org.junit.Assert.*;

public class SiegeLayoutTest {
    private static final int X=-731, Z=293, R=200, SIDE=2*R+1;

    // The test oracle flood-fills the original one-block raster, independently of layout sampling.
    private static boolean[] mainland(byte[] tile) {
        int[] queue=new int[tile.length];
        int head=0,tail=0,center=tile.length/2;
        boolean[] land=new boolean[tile.length];
        assertNotEquals(1,tile[center]);
        queue[tail++]=center;
        land[center]=true;
        int[] offsets={-1,1,-SIDE,SIDE};
        while(head<tail){
            int p=queue[head++];
            for(int delta:offsets){
                int q=p+delta;
                if(q<0 || q>=tile.length || Math.abs(p%SIDE-q%SIDE)>1 || land[q] || tile[q]==1)continue;
                land[q]=true;
                queue[tail++]=q;
            }
        }
        return land;
    }

    private static int cell(int x,int z){
        int u=x-X+R,v=z-Z+R;
        return u<0 || v<0 || u>=SIDE || v>=SIDE ? -1 : u+SIDE*v;
    }

    private static SiegeLayout check(byte[] tile,double angle) {
        SiegeTerrain terrain=new SiegeTerrain(){
            public int height(int x,int z){
                int i=cell(x,z);
                return i<0 || tile[i]==1 ? Integer.MIN_VALUE : 71;
            }
            public int priority(int x,int z){
                int i=cell(x,z);
                if(i<0 || tile[i]==1 || tile[i]==4)return -1;
                return x==X && z==Z?4:tile[i]==3?3:0;
            }
        };
        SiegeLayout layout=SiegeSeeds.layout(terrain,X,Z,R,angle);
        assertNotNull(layout);
        int n=layout.zones.size();
        assertTrue(n>=3 && n<=5);
        SiegeZone center=layout.zones.get(n/2);
        assertEquals(SiegeZone.SQUARE,center.kind);
        assertEquals("C",center.letter);
        assertEquals(X,center.x);
        assertEquals(Z,center.z);
        boolean[] land=mainland(tile);
        var points=new ArrayList<>(layout.zones);
        points.add(layout.friendly);
        points.add(layout.enemy);
        for(int i=0;i<points.size();i++){
            SiegeZone a=points.get(i);
            int at=cell(a.x,a.z);
            assertTrue("off chart "+a,at>=0);
            assertNotEquals("water "+a,1,tile[at]);
            assertTrue("island "+a,land[at]);
            assertTrue("building "+a,terrain.priority(a.x,a.z)>=0);
            assertEquals(71,a.level);
            int radius=i<n?SiegeSeeds.radius(layout.radius,n,i):42;
            for(int j=0;j<i;j++){
                SiegeZone b=points.get(j);
                int other=j<n?SiegeSeeds.radius(layout.radius,n,j):42;
                assertTrue(a+" overlaps "+b,Math.hypot(a.x-b.x,a.z-b.z)>radius+other);
            }
            if(i>=n)continue;
            int dry=0,total=0;
            for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                if(x*x+z*z>radius*radius)continue;
                int k=cell(a.x+x,a.z+z);
                total++;
                if(k>=0 && land[k] && tile[k]!=4)dry++;
            }
            assertTrue("wet district "+a,dry*2>total);
        }
        return layout;
    }

    @Test public void obliquePeninsulaAvoidsBothBays(){
        byte[] tile=new byte[SIDE*SIDE];
        for(int x=-R;x<=R;x++)for(int z=-R;z<=R;z++){
            if(Math.abs(z-x*.45)>110-.18*x || x>167)tile[cell(X+x,Z+z)]=1;
            else if(Math.abs(z)>35 && Math.abs(x)<16)tile[cell(X+x,Z+z)]=4;
        }
        SiegeLayout layout=check(tile,Math.atan2(.45,1));
        assertTrue(layout.friendly.x>layout.enemy.x);
    }

    @Test public void coastFacesWaterAndRoadOnIslandIsUnreachable(){
        byte[] tile=new byte[SIDE*SIDE];
        for(int x=-R;x<=R;x++)for(int z=-R;z<=R;z++){
            // A narrow channel must not be skipped even with a coarse candidate grid.
            if(x==83 || x+z>159)tile[cell(X+x,Z+z)]=1;
            else if(x>83)tile[cell(X+x,Z+z)]=3;
        }
        SiegeLayout fromEast=check(tile,0),fromWest=check(tile,Math.PI);
        assertTrue(fromEast.friendly.x>fromEast.enemy.x);
        assertTrue(fromWest.friendly.x<fromWest.enemy.x);
    }

    @Test public void insufficientConnectedLandNeverProducesOceanFallback(){
        assertNull(SiegeSeeds.layout((x,z)->Integer.MIN_VALUE,X,Z,R,0));
        assertNull(SiegeSeeds.layout((x,z)->Math.hypot(x-X,z-Z)<36?71:Integer.MIN_VALUE,X,Z,R,0));
    }
}
