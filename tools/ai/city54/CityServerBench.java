package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelStorageSource;

/** An isolated vanilla test server. No network, no saved games, no properties changes.
 * CityIndex extracts CampaignCityWork.Index verbatim. See run.py. */
public class CityServerBench {
    static long start, heap, changed;
    static final long MB = 1L<<20;
    static void note(String s) {
        sample();
        System.out.printf(Locale.ROOT,"CITY54 %.3fs samplePeakMiB=%d %s%n",(System.nanoTime()-start)*1e-9,heap/MB,s);
    }
    static void sample() {
        Runtime rt=Runtime.getRuntime();
        heap=Math.max(heap,rt.totalMemory()-rt.freeMemory());
    }
    public static void main(String[] args) {
        try { run(Integer.parseInt(args[0])); }
        catch (Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
    static void run(int radius) throws Exception {
        start=System.nanoTime();
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var storage=LevelStorageSource.createDefault(Files.createTempDirectory(Path.of("."),"city54-")).createAccess("plain");
        var packs=ServerPacksSource.createPackRepository(storage);
        var test=new TestFunction("city","city","city",100,0,true,h->{});
        var batch=new GameTestBatch("city", List.of(test),null,null);
        try(var server=GameTestServer.create(Thread.currentThread(),storage,packs,List.of(batch),BlockPos.ZERO)) {
            if(!server.initServer())throw new AssertionError();
            var world=server.overworld();
            if(radius==0){RoadsideTest.run(world);return;}
            // Test server flat layers are thin. Put the city at y=70 and seed only
            // the surface of touched chunks. This flat fixture excludes excavation costs.
            note("ready r="+radius);
            var p=new CityParams();
            p.radius=radius; p.capital=CityParams.capitalRadius(radius);
            p.province=CityIdentity.mainlandProvince(1234,0,0);
            int span=CityHeights.span(radius);
            var h=new CityHeights(-span/2,-span/2,span,63);
            Arrays.fill(h.ground,70);
            var plan=CityPlanner.plan(h,p,0,0,radius+(p.capital?6:12),0,70,1234L);
            note("plan="+plan.size()+" houses="+plan.houses.size()+" streets="+plan.streets.size()+" station="+(plan.station!=null)+" airport="+(plan.airport!=null)+" "+plan.kind+" "+plan.log.stream().filter(s->s.startsWith("districts:")).toList());
            if(plan.size()==0 || plan.station==null || p.capital && plan.airport==null)throw new AssertionError();
            var idx=new CityIndex.Index(plan);
            var states=new BlockState[plan.palette.size()];
            int fallback=0;
            for(int i=0;i<states.length;i++){
                String id=plan.palette.get(i);
                if(!id.startsWith("minecraft:"))fallback++;
                states[i]=BlockStateParser.parseForBlock(world.holderLookup(Registries.BLOCK),CityBlocks.fallback(id),false).blockState();
            }
            List<Long> chunks=new ArrayList<>(idx.byChunk.keySet());
            chunks.sort(Comparator.comparingInt((Long k)->ChunkPos.getZ(k)).thenComparingInt(k->ChunkPos.getX(k)));
            note("index chunks="+chunks.size()+" modPaletteFallbacks="+fallback);
            var pos=new BlockPos.MutableBlockPos();
            var times=new ArrayList<Double>();
            int flags=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
            // Setup is measured separately, excluded from placement. Hold chunks to isolate
            // the cost of placement, lighting, block entities, shapes and server ticks.
            for(long chunk:chunks){
                int x=ChunkPos.getX(chunk),z=ChunkPos.getZ(chunk);
                world.setChunkForced(x,z,true);
                world.getChunk(x,z);
                for(int a=x*16;a<x*16+16;a++)for(int b=z*16;b<z*16+16;b++)
                    world.setBlock(pos.set(a,70,b),Blocks.GRASS_BLOCK.defaultBlockState(),flags);
                sample();
            }
            note("terrain ready");
            int processed=0;
            for(int pass=0;pass<2;pass++){
                int group=0,at=1;
                long begun=System.nanoTime();
                times.clear();
                while(group<chunks.size()){
                    long tick=System.nanoTime();
                    int done=0;
                    while(group<chunks.size() && done<40000 && System.nanoTime()-tick<20_000_000L){
                        int[] list=idx.byChunk.get(chunks.get(group));
                        if(at==list.length){ group++; at=1; continue; }
                        int i=list[at++];
                        pos.set(idx.ox[i],idx.oy[i],idx.oz[i]);
                        BlockState want=states[idx.oid[i]];
                        if(pass==1){
                            BlockState cur=world.getBlockState(pos);
                            Block b=cur.getBlock();
                            if(!(b instanceof CrossCollisionBlock || b instanceof WallBlock || b instanceof StairBlock))continue;
                            want=Block.updateFromNeighbourShapes(cur,world,pos);
                        } else processed++;
                        if(world.getBlockState(pos)!=want && world.setBlock(pos,want,flags)) { done++; changed++; }
                    }
                    server.tickChildren(()->false);
                    for(int k=0;k<128 && server.pollTask();k++){}
                    sample();
                    times.add((System.nanoTime()-tick)*1e-6);
                }
                Collections.sort(times);
                note(String.format(Locale.ROOT,"pass=%d sec=%.3f processed=%d changed=%d ticks=%d mean=%.2f p95=%.2f p99=%.2f max=%.2f over50=%d",
                    pass,(System.nanoTime()-begun)*1e-9,processed,changed,times.size(),
                    times.stream().mapToDouble(Double::doubleValue).average().orElseThrow(),
                    times.get((int)(times.size()*.95)),times.get((int)(times.size()*.99)),times.get(times.size()-1),
                    times.stream().filter(t->t>50).count()));
            }
            if(processed!=plan.size()||changed==0)throw new AssertionError();
            note("complete");
        }
        note("closed");
    }
}
