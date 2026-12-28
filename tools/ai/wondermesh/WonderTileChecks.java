package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.worldgen.continent.WonderReference;
import com.yourname.radaraddon.dhground.client.WonderArtChecks;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Registry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import java.util.Arrays;
import java.util.Locale;

public final class WonderTileChecks {
    public static void dry(TerrainWorldSnapshot snap, RandomState random) {
        var bridge=new DhGroundContinent(snap,true,random.router().finalDensity());
        require(bridge.active() && bridge.wonders()==null && bridge.ceiling(0,0,96)==bridge.nativeCeiling(0,0,96)
                && bridge.riverWater(0,0)==DhGroundTile.NO_WATER, "dry guide");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void codecs(DhGroundTile t) throws Exception {
        byte[] bytes = DhGroundDiskCache.encode(t, t.truth);
        var disk = DhGroundDiskCache.decode(bytes);
        require(Arrays.equals(t.truth,disk.truth) && Arrays.equals(t.corners,disk.corners)
                && Arrays.equals(t.cornerWater,disk.cornerWater), "disk");
        try {
            DhGroundDiskCache.decode(Arrays.copyOf(bytes,bytes.length-1));
            throw new AssertionError("truncated overlay accepted");
        } catch (java.io.IOException expected) { /* cache miss */ }
        int[] observed = new int[t.truth.length];
        int k = 0;
        while (t.truth[k]==0) k++;
        int saved = t.truth[k];
        observed[k] = DhGroundTile.TRUTH_LEAVES;
        var merged = disk.withObservations(observed);
        require(merged.truth[k]==observed[k] && disk.truth[k]==saved && t.truth[k]==saved, "observation priority");
        for (int i=0; i<observed.length; i++) if (i!=k)
            require(merged.truth[i]==t.truth[i] && observed[i]==0, "unobserved");
        require(DhGroundDiskCache.decode(DhGroundDiskCache.encode(merged)).truth==null, "observation persisted");
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DhGroundTilesPacket.encode(new DhGroundTilesPacket(0,new DhGroundTile[]{disk}),buf);
            var wire = DhGroundTilesPacket.decode(buf).tiles[0];
            require(!buf.isReadable() && Arrays.equals(wire.truth,t.truth) && Arrays.equals(wire.palette,t.palette)
                    && Arrays.equals(wire.cornerWater,t.cornerWater) && Arrays.equals(wire.corners,t.corners), "packet");
        } finally { buf.release(); }
    }

    public static void check(TerrainWorldSnapshot snap, NoiseBasedChunkGenerator gen, RandomState random,
                             Registry<Biome> biomes, LevelHeightAccessor h) throws Exception {
        var finalDensity = random.router().finalDensity();
        var bridge = new DhGroundContinent(snap,true,finalDensity);
        require(bridge.active() && bridge.wonders()!=null, "TERR-2");
        require(new DhGroundContinent(snap,false,finalDensity).wonders()==null, "dimension");
        require(new DhGroundContinent(snap,true,random.router().initialDensityWithoutJaggedness()).wonders()==null,"native");
        var maker = new DhGroundMaker(gen,random,biomes,h,true,snap,DhGroundMaker.HEIGHTS_FINAL);
        var ref = new WonderReference(snap);
        ref.survey(bridge,bridge.wonders());
        int size = DhGroundTile.size(0), cell = DhGroundTile.cell(0);
        int total=0;
        for (var p : ref.peaks) {
            int x=p.x(), z=p.z(), tx=Math.floorDiv(x,size), tz=Math.floorDiv(z,size);
            long start=System.nanoTime();
            var t=maker.make(0,tx,tz);
            long elapsed=System.nanoTime()-start;
            int actual=t.corner(Math.floorMod(x,size)/cell,Math.floorMod(z,size)/cell);
            require(actual==p.height() && maker.groundFresh(x,z)==actual, "clipped "+p+" got "+actual);
            require(t.truth!=null, "blank "+p.name());
            int count=0, best=-1, d2=Integer.MAX_VALUE;
            for(int k=0;k<t.truth.length;k++) {
                if(t.truth[k]==0) continue;
                int wx=tx*size+2*(k/32)+1, wz=tz*size+2*(k%32)+1;
                int d=(wx-x)*(wx-x)+(wz-z)*(wz-z);
                if(d<d2){best=k; d2=d;}
                int expected=ref.cap(wx,wz);
                require(expected!=0 && t.truth[k]==(DhGroundTile.TRUTH_RGB|expected),"surface "+p.name());
                count++;
            }
            total+=count;
            int nearest=t.truth[best]&0xffffff;
            System.out.printf(Locale.ROOT,"%s site=%d x=%d z=%d top=%d mesh=%d ceiling=%d cap=%s #%06X nearestRGB=#%06X art=#%06X caps=%d tileMs=%.2f%n",
                    p.name(),p.id(),x,z,p.height(),actual,bridge.ceiling(x,z,96),p.rock(),p.rgb(),nearest,WonderArtChecks.art(nearest),count,elapsed/1e6);
            require(finalDensity.compute(new net.minecraft.world.level.levelgen.DensityFunction.SinglePointContext(x,actual,z))>0,
                    "missing actual solid");
            codecs(t);
            var adjacent = maker.make(0,tx+1,tz);
            for(int j=0;j<=8;j++) require(t.corner(8,j)==adjacent.corner(0,j),"seam");
            for (int tier=1; tier<=3; tier++) {
                int width=DhGroundTile.size(tier);
                var coarse=maker.make(tier,Math.floorDiv(x,width),Math.floorDiv(z,width));
                require(coarse.truth!=null,"empty coarse tile "+tier);
                for (int a=0;a<=8;a++) for(int b=0;b<=8;b++) {
                    int px=coarse.tx*width+a*coarse.cell(), pz=coarse.tz*width+b*coarse.cell();
                    var col=bridge.wonders().column(px,pz);
                    if(col!=null) require(coarse.corner(a,b)>=col.top(),"LOD clipping at "+px+","+pz);
                }
            }
        }
        int wx=ref.wetX,wz=ref.wetZ;
        var water=maker.make(0,Math.floorDiv(wx,size),Math.floorDiv(wz,size));
        require(DhGroundWater.cornerTop(water,Math.floorMod(wx,size)/cell,Math.floorMod(wz,size)/cell)==ref.wetY,"water tile");
        codecs(water);
        var outside=maker.make(0,999,999);
        require(outside.truth==null && bridge.wonders(0,999,999)==null,"outside");
        require(Arrays.equals(DhGroundDiskCache.encode(outside),DhGroundDiskCache.encode(outside,null)),"ordinary tile");
        int hits=0;
        for (int i=0;i<30000;i++) if(bridge.wonders(0,1000+(i&511),1000)==null) hits++;
        var bean=(com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
        long thread=Thread.currentThread().getId(), before=bean.getThreadAllocatedBytes(thread), start=System.nanoTime();
        for (int i=0;i<200000;i++) if(bridge.wonders(0,1000+(i&511),1000)==null) hits++;
        long time=System.nanoTime()-start, allocated=bean.getThreadAllocatedBytes(thread)-before;
        require(hits==230000,"outside gate");
        System.out.printf(Locale.ROOT,"PASS fingerprint=%x verifiedRGB=%d waterY=%d outsideNsPerTile=%.1f allocated=%d%n",
                bridge.fingerprint(),total,ref.wetY,time/200000.,allocated);
    }
}
