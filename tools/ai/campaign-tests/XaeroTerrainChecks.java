package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignRegion;
import com.yourname.radaraddon.campaign.OperationGeometry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.concurrent.Executor;
import static com.yourname.radaraddon.campaign.client.XaeroLand.*;

/** Real client geometry and recorder, no world, OpenGL context or network. */
public final class XaeroTerrainChecks {
    static final int N=OperationGeometry.RELIEF,STEP=32,ORIGIN=-N*STEP/2;
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }
    static CompoundTag region(int w,int h,BitSet blue) {
        CompoundTag region=new CompoundTag(),g=new CompoundTag();
        int x=ORIGIN,z=ORIGIN;
        int[] u={0,1,2,3,3,3,3,2,1,0,0,0},v={0,0,0,0,1,2,3,3,3,3,2,1};
        for (int i=0;i<12;i++) {
            region.putDouble("x"+i,x+w*STEP*u[i]/3.);
            region.putDouble("z"+i,z+h*STEP*v[i]/3.);
        }
        g.putInt("x",x);g.putInt("z",z);g.putInt("w",w);g.putInt("h",h);
        g.putInt("step",STEP);g.putLongArray("bits",blue.toLongArray());
        region.put("control92",g);
        return region;
    }
    static CompoundTag relief(byte[] image) {
        CompoundTag tag=new CompoundTag();
        tag.putDouble("x",ORIGIN); tag.putDouble("z",ORIGIN);
        tag.putDouble("w",N*STEP);tag.putDouble("h",N*STEP);
        tag.putByteArray("image",image);
        return tag;
    }
    private static int pos(int x,int z) { return x+z*N; }
    private static int world(int i) { return ORIGIN+STEP*i+STEP/2; }
    private static void morphology() {
        byte[] chart=new byte[N*N];
        Arrays.fill(chart,(byte)4);
        BitSet blue=new BitSet();
        for (int z=0;z<N;z++) {
            blue.set(pos(0,z),pos(180,z));
            Arrays.fill(chart,pos(0,z),pos(25,z),(byte)1);
            Arrays.fill(chart,pos(60,z),pos(63,z),(byte)6);
            Arrays.fill(chart,pos(180,z),pos(181,z),(byte)6);
            Arrays.fill(chart,pos(240,z),pos(242,z),(byte)6);
            blue.clear(pos(60,z),pos(63,z));
        }
        for (int z=80;z<94;z++) blue.clear(pos(106,z),pos(120,z));
        for (int z=190;z<236;z++) blue.clear(pos(76,z),pos(145,z));
        for (int z=50;z<100;z++) Arrays.fill(chart,pos(280,z),pos(340,z),(byte)0);
        for (int z=140;z<180;z++) Arrays.fill(chart,pos(280,z),pos(340,z),(byte)6);
        blue.clear(pos(84,32));blue.clear(pos(84,33));blue.set(pos(198,190));
        blue.set(pos(180,100),pos(190,100));
        blue.clear(pos(177,35),pos(180,35));
        var record=region(N,N,blue);
        var g=new ControlLayer(record.getCompound("control92"));
        var tag=relief(chart);
        var terrain=XaeroTerrain.chart(tag,XaeroTerrain.NONE);
        check(terrain==XaeroTerrain.chart(tag.copy(),terrain),"unchanged source was replaced");
        chart[pos(1,15)]=4;
        var r=CampaignRegion.load(record);
        r.exclusions.add(new net.minecraft.world.phys.Vec3(world(140),128,world(50)));
        var land=new XaeroLand(r,g,terrain);
        int[] towns={world(113),world(87),0};
        var sides=land.colors(g,towns);
        check(sides[pos(1,15)]==0 && sides[pos(20,310)]==0,"external sea including coastal blue bit");
        check(sides[pos(299,80)]==0 && sides[pos(299,160)]==0,"inland sea or wide lake");
        check(sides[pos(61,36)]==FRIEND && sides[pos(241,40)]==ENEMY,"same-bank rivers");
        check(sides[pos(180,40)]==0,"different banks bridged");
        check(sides[pos(84,32)]==FRIEND && sides[pos(198,190)]==ENEMY,"tiny islands");
        check(sides[pos(187,100)]==ENEMY && sides[pos(178,35)]==FRIEND,"thin spurs");
        check(sides[pos(113,87)]==FRIEND && towns[2]==0,"surrounded town and unchanged flag");
        check(sides[pos(108,202)]==ENEMY && sides[pos(140,50)]==0,"real pocket and spawn exclusion");
        check(g.blue.equals(blue) && Arrays.equals(blue.toLongArray(),record.getCompound("control92").getLongArray("bits")),"mutated ownership");
    }

    private static void cells() {
        int cases=0;
        for (int p=0;p<256;p++) {
            var shape=XaeroTile.TILES[p];
            if (shape==null) continue;
            cases++;
            boolean front=false,full=true;
            for (int k=0;k<4;k++) {
                int a=(p>>(2*k))&3,b=(p>>(2*((k+1)%4)))&3;
                front|=a+b==3;
                full&=a!=0;
            }
            check(front==shape.hasFront(),"front along ocean or missing at "+p);
            for (long joins:new long[]{0L,0x003500cb00cb0035L,0x00cb0035003500cbL}) {
                var c=ThreatCanvas.recorder(.5f);
                shape.fill(c,0,0,1,1,joins);
                var r=c.recording();
                double area=0;
                for (int i=0;i<r.n*2;i+=6) {
                    var a=r.xy;
                    double u=a[i+2]-a[i],v=a[i+3]-a[i+1],w=a[i+4]-a[i],h=a[i+5]-a[i+1];
                    check(u*h>w*v,"inverted or degenerate triangle");
                    area+=(u*h-w*v)*.5;
                }
                check(area<=1 && (!full || area==1),"land gap or overlap at "+p);
            }
        }
        check(cases==81,"all marching square configurations");
    }

    private static void updates() {
        var workers=new ArrayDeque<Runnable>();
        Executor worker=workers::add,client=Runnable::run;
        var cache=new XaeroRegions();
        var regions=new ListTag();
        var blue=new BitSet();
        blue.set(0,8192);
        regions.add(region(128,128,blue));
        regions.add(region(100,100,blue));
        byte[] img=new byte[N*N];
        Arrays.fill(img,(byte)3);
        var source=XaeroTerrain.chart(relief(img),XaeroTerrain.NONE);
        cache.update(regions,source,worker,client);
        cache.update(regions.copy(),source,worker,client);
        check(workers.size()==1 && cache.visible().isEmpty(),"duplicate or partial survey");
        workers.remove().run();
        var a=cache.visible().get(0);
        var b=cache.visible().get(1);
        for (int i=0;i<12;i++) {
            blue.clear(i);
            regions.set(0,region(128,128,blue));
            cache.update(regions,source,worker,client);
        }
        check(workers.size()==1,"unbounded job queue");
        workers.remove().run();workers.remove().run();
        var c=cache.visible().get(0);
        check(c!=a && c.land==a.land && cache.visible().get(1)==b,"coast or unaffected province rebuilt");
        cache.update(regions.copy(),source,worker,client);
        check(workers.isEmpty(),"identical snapshot");
        cache.update(regions,XaeroTerrain.NONE,worker,client);
        cache.clear();
        workers.remove().run();
        check(cache.visible().isEmpty(),"late result leaked across logout");
    }

    private static void zoom() {
        BitSet blue=new BitSet();
        for (int j=0;j<512;j++) blue.set(j*1024,j*1024+600+j/16);
        var tag=region(1024,512,blue);
        var chart=relief(new byte[N*N]);
        Arrays.fill(chart.getByteArray("image"),(byte)3);
        chart.putDouble("w",1024*STEP);chart.putDouble("h",512*STEP);
        var t=new XaeroTerritory(tag,XaeroTerrain.chart(chart,XaeroTerrain.NONE),null);
        check(t.mesh.runs()<4000,"uniform area not compressed");
        var c=ThreatCanvas.recorder(.5f);
        t.draw(c,new XaeroViewport(1600,900,world(95),world(95),1e6,1));
        check(c.recording().n>0 && c.recording().n<40,"high zoom failed to cull invisible rows");
        c=ThreatCanvas.recorder(.5f);
        t.draw(c,new XaeroViewport(1600,900,1e7,1e7,.25,1));
        check(c.recording().n==0,"offscreen vertices");
        System.out.println("524288 cells, "+t.mesh.runs()+" cached runs");
    }

    public static void main(String[] args) {
        morphology(); cells(); updates(); zoom();
        System.out.println("PASS Xaero coast, holes, city, rivers, pockets, mesh, snapshot reuse, shutdown and zoom");
    }
}
