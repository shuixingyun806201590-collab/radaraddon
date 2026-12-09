import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Focused follow-up after exact native buffers are wired into the production sampler; not a repeated broad terrain scan. */
public final class NativeSamplerIntegrationReview {
    static final AtomicLong checks=new AtomicLong();
    static void check(boolean ok,String text){checks.incrementAndGet();if(!ok)throw new AssertionError(text);}
    static void bits(double a,double b,String text){check(Double.doubleToLongBits(a)==Double.doubleToLongBits(b),text+" "+a+" != "+b);}
    static void focused(String name,NoiseGeneratorSettings original,NoiseGeneratorSettings continent,HolderLookup.Provider provider,
                        ProductionTransitionReview.Gen inner)throws Exception{
        var sampler=new ContinentTransitionSampler(original,continent,ProductionTransitionReview.biomes(provider),
                provider.lookupOrThrow(Registries.NOISE),ProductionTransitionReview.SEED,ProductionTransitionReview.snapshot);
        var combined=ContinentWorldOverlay.combine(original,continent,sampler);
        var outer=new ProductionTransitionReview.Gen(name,original,provider,false);
        var mixed=new ProductionTransitionReview.Gen(name+"-with-native-buffers",combined,provider,false);
        int[][] centers=name.equals("overworld")?new int[][]{{-33175,3825,83},{-32781,2761,66}}:new int[][]{{-32213,11177,106},{-31519,2545,145}};
        int checked=0;
        for(int[] center:centers)for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
            int x=center[0]+dx,z=center[1]+dz;double weight=ContinentRegion.weight(ProductionTransitionReview.table.distance(x,z));
            double expected=outer.top(x,z)+(inner.top(x,z)-(double)outer.top(x,z))*weight;
            bits(expected,sampler.height(x,z),"integrated sampler equals independently sampled native branch heights");
            NoiseColumn col=mixed.column(x,z);checked++;
            check(!ProductionTransitionReview.cap(mixed,x,z,col),"focused native column did not regain exposed shell");
            check(ProductionTransitionReview.fluidTop(col)<=Math.max(63,ProductionTransitionReview.solidTop(col)),"no high hanging fluid");
            if(dx==0&&dz==0)check(mixed.top(x,z)==center[2],"original validated witness height unchanged");
        }
        int endpoints=0;
        for(boolean outside:new boolean[]{true,false}){
            List<int[]> points=ProductionTransitionReview.boundary(outside).stream()
                    .filter(p->{double d=ProductionTransitionReview.table.distance(p[0],p[1]);return outside?d<241.5:d>=63;}).toList();
            for(int index=0;index<points.size();index+=6){
                int[] p=points.get(index);var reference=outside?outer:inner;
                NoiseColumn a=reference.column(p[0],p[1]),b=mixed.column(p[0],p[1]);endpoints++;
                for(int y=-64;y<320;y++)check(a.getBlock(y)==b.getBlock(y),"focused endpoint block/fluid mismatch at "+p[0]+","+y+","+p[1]);
            }
        }
        check(sampler.nativeBufferBuilds()>0,"production sampler actually uses new native buffers");
        check(sampler.nativeBufferCount()<=128,"both branch buffer bounds");
        System.out.printf("INTEGRATED_FOCUSED original=%s witnessColumns=%d fullEndpointColumns=%d pairs=%d nativeBufferBuilds=%d nativeBufferCount=%d%n",
                name,checked,endpoints,sampler.sampleMisses(),sampler.nativeBufferBuilds(),sampler.nativeBufferCount());
    }
    static void concurrent(NoiseGeneratorSettings original,NoiseGeneratorSettings continent,HolderLookup.Provider p,
                           ProductionTransitionReview.Gen inner)throws Exception{
        var sampler=new ContinentTransitionSampler(original,continent,ProductionTransitionReview.biomes(p),
                p.lookupOrThrow(Registries.NOISE),ProductionTransitionReview.SEED,ProductionTransitionReview.snapshot);
        var outer=new ProductionTransitionReview.Gen("concurrent-independent-native",original,p,false);
        Map<Long,Double> expected=new HashMap<>();List<int[]> points=new ArrayList<>();
        int bx=-33184,bz=3824;
        for(int x=bx;x<bx+16;x++)for(int z=bz;z<bz+16;z++){
            double w=ContinentRegion.weight(ProductionTransitionReview.table.distance(x,z));
            expected.put(ProductionTransitionReview.key(x,z),outer.top(x,z)+(inner.top(x,z)-(double)outer.top(x,z))*w);
            points.add(new int[]{x,z});
        }
        ExecutorService pool=Executors.newFixedThreadPool(4);CyclicBarrier barrier=new CyclicBarrier(4);
        List<Future<Integer>> jobs=new ArrayList<>();
        for(int thread=0;thread<4;thread++){
            final int seed=thread;
            jobs.add(pool.submit(()->{
                List<int[]> shuffled=new ArrayList<>(points);Collections.shuffle(shuffled,new Random(333+seed));barrier.await();
                for(int[] q:shuffled)bits(sampler.height(q[0],q[1]),expected.get(ProductionTransitionReview.key(q[0],q[1])),"concurrent integrated sample");
                return sampler.nativeBufferCount();
            }));
        }
        try{for(Future<Integer> job:jobs)check(job.get(30,TimeUnit.SECONDS)<=2,"one tile per branch per thread");}
        finally{pool.shutdownNow();}
        check(sampler.cacheSize()==256,"shared immutable height cache has exactly the 256 requested columns");
        check(sampler.nativeBufferCount()==0,"main thread acquired no worker's mutable native buffers");
        check(sampler.nativeBufferBuilds()>0&&sampler.nativeBufferBuilds()<=8,"four threads build at most one buffer per branch");
        System.out.printf("INTEGRATED_CONCURRENT threads=4 columns=256 heightCache=%d pairsIncludingRaces=%d nativeBufferBuilds=%d mainNativeBuffers=%d%n",
                sampler.cacheSize(),sampler.sampleMisses(),sampler.nativeBufferBuilds(),sampler.nativeBufferCount());
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();long start=System.nanoTime();
        var shape=CampaignSingleZone.shape(ProductionTransitionReview.SEED);
        ProductionTransitionReview.xs=shape.xs();ProductionTransitionReview.zs=shape.zs();
        ProductionTransitionReview.table=ZoneDistanceTable.build(shape.xs(),shape.zs(),
                (x,z)->CampaignSingleZone.signedDistance(shape.xs(),shape.zs(),x,z));
        ContinentGuide guide;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[1]))))){guide=ContinentGuide.read(in);}
        check(guide!=null&&guide.matches(ProductionTransitionReview.SEED,shape.xs(),shape.zs()),"actual saved guide matches");
        TerrainWorldSnapshot.begin(ProductionTransitionReview.OWNER,ProductionTransitionReview.SEED);
        TerrainWorldSnapshot.publish(ProductionTransitionReview.OWNER,ProductionTransitionReview.SEED,ProductionTransitionReview.table,guide,shape.xs(),shape.zs(),1234);
        ProductionTransitionReview.snapshot=TerrainWorldSnapshot.capture(ProductionTransitionReview.OWNER,ProductionTransitionReview.SEED);
        ZoneTerrain.set(null);ContinentTerrain.set(null);
        var privatePack=PrivateTerrainFixture.load(Path.of(args[0]));var vanilla=VanillaRegistries.createLookup();
        var inner=new ProductionTransitionReview.Gen("private-inner",privatePack.settings(),privatePack.provider(),true);
        var settings=vanilla.lookupOrThrow(Registries.NOISE_SETTINGS);
        NoiseGeneratorSettings original=settings.getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        focused("overworld",original,privatePack.settings(),vanilla,inner);
        focused("amplified",settings.getOrThrow(NoiseGeneratorSettings.AMPLIFIED).value(),privatePack.settings(),vanilla,inner);
        concurrent(original,privatePack.settings(),vanilla,inner);
        NativeHeightCacheReview.initializeApi();
        long helperBefore=NativeHeightCacheReview.checks.get();
        NativeHeightCacheReview.failureRecovery(original,vanilla);
        checks.addAndGet(NativeHeightCacheReview.checks.get()-helperBefore);
        long before=ProductionTransitionReview.checks;
        ProductionTransitionReview.cacheAndEpoch(original,privatePack.settings(),vanilla);
        checks.addAndGet(ProductionTransitionReview.checks-before);
        System.out.printf(Locale.ROOT,"PASS nativeSamplerIntegration checks=%d elapsedSeconds=%.3f actualProductionSampler=true broadWindowsRepeated=false ForgeBoot=false%n",
                checks.get(),(System.nanoTime()-start)/1e9);
    }
}

