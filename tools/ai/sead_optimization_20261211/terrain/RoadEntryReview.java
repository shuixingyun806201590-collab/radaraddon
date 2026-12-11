import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.campaign.road.*;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.*;
import java.lang.reflect.*;
import java.lang.management.*;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

/** Actual current and exact d710 source classes, constructor-name relocation only. */
public final class RoadEntryReview {
    private static final long SEED=1035533366142517453L;
    private static final LevelHeightAccessor HEIGHT=LevelHeightAccessor.create(-64,384);
    private static final com.sun.management.ThreadMXBean MX=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    private static final CompilationMXBean JIT=ManagementFactory.getCompilationMXBean();
    private static HolderLookup.Provider lookup;
    private static BiomeSource biomes;
    private static int checks;
    private static volatile long sink;
    private static Block airSolid;

    private static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    private static RoadTerrain road(NoiseGeneratorSettings settings,LevelHeightAccessor height,TerrainWorldSnapshot snapshot,boolean before)throws Exception{
        Class<?> c=Class.forName("com.yourname.radaraddon.campaign.CampaignRoadNoise"+(before?"Before":""));
        Constructor<?> ctor=c.getDeclaredConstructors()[0];ctor.setAccessible(true);
        return (RoadTerrain)ctor.newInstance(biomes,Holder.direct(settings),lookup.lookupOrThrow(Registries.NOISE),SEED,height,RoadArea.open(),Thread.currentThread(),snapshot);
    }
    private static void exact(String label,NoiseGeneratorSettings settings,LevelHeightAccessor height,TerrainWorldSnapshot snapshot,int[][] points)throws Exception{
        var before=road(settings,height,snapshot,true);var after=road(settings,height,snapshot,false);
        for(int[] p:points){
            int[] want=before.column(p[0],p[1]);
            for(int spacing:new int[]{32,16,8,2,0,-1})check(Arrays.equals(want,after.column(p[0],p[1],spacing)),label+" real road spacing="+spacing+" point="+Arrays.toString(p)+" want="+Arrays.toString(want));
            check(Arrays.equals(want,after.column(p[0],p[1])),label+" no-hint original column retained");
            check(before.floor(p[0],p[1])==after.floor(p[0],p[1]),label+" separate floor retained");
            check(before.surface(p[0],p[1])==after.surface(p[0],p[1]),label+" separate surface retained");
        }
        check(TerrainWorldSnapshot.bound()==null,label+" scope restored");
        System.out.println("ROAD_EXACT recipe="+label+" points="+points.length+" spacings=32,16,8,2,0,-1");
    }
    private static void spacing(NoiseGeneratorSettings settings)throws Exception{
        var after=road(settings,HEIGHT,null,false);Field fine=after.getClass().getDeclaredField("columns"),sparse=after.getClass().getDeclaredField("sparseColumns");fine.setAccessible(true);sparse.setAccessible(true);
        after.column(0,0);after.column(0,0,-1);after.column(0,0,0);check(fine.get(after)==null&&sparse.get(after)==null,"unspecified original dispatch no caches");
        after.column(0,0,32);check(fine.get(after)==null&&sparse.get(after)!=null,"coarse dispatch single cache only");
        after.column(0,0,8);check(fine.get(after)!=null&&sparse.get(after)!=null,"fine dispatch original tile independent");
        class Spy implements RoadTerrain {int step,x,z,calls;public int floor(int x,int z){throw new AssertionError();}public int surface(int x,int z){throw new AssertionError();}public boolean blocked(int x,int z){return false;}public int[] column(int x,int z,int spacing){step=spacing;this.x=x;this.z=z;calls++;return new int[]{80,90};}}
        Spy spy=new Spy();RoadHeights h=new RoadHeights(spy,8),coarse=h.withCell(32);h.at(-2,3);check(spy.step==8&&spy.x==-12&&spy.z==28,"exact fine centre and spacing retained");coarse.fine(-99,101);check(spy.step==32&&spy.x==-99&&spy.z==101,"coarse exact position retained");h.fine(-99,101);check(spy.calls==2,"real RoadHeights already shares result memo");
        System.out.println("ROAD_DISPATCH original-no-hint/coarse-single/fine-tile/shared-result-memo PASS");
    }
    private static void airSolid(NoiseGeneratorSettings s)throws Exception{
        check(airSolid.defaultBlockState().isAir()&&airSolid.defaultBlockState().blocksMotion(),"actual registered air-solid properties");
        var r=s.noiseRouter();var f=DensityFunctions.yClampedGradient(0,120,-1,1);
        var special=new NoiseGeneratorSettings(s.noiseSettings(),airSolid.defaultBlockState(),Blocks.WATER.defaultBlockState(),new NoiseRouter(r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),f,r.veinToggle(),r.veinRidged(),r.veinGap()),s.surfaceRule(),s.spawnTarget(),63,true,false,false,false);
        exact("real-road-air-solid",special,HEIGHT,null,new int[][]{{0,0},{-1,-1},{-17,15},{16,-16}});
        var old=road(special,HEIGHT,null,true);int[] v=old.column(0,0);
        check(v[0]>v[1]&&v[1]==HEIGHT.getMinBuildHeight(),"actual old road early exit leaves missing surface");
        check(old.surface(0,0)>v[1],"actual independent surface differs from paired early-exit oracle");
    }
    private static void regional(Path pack,NoiseGeneratorSettings vanilla)throws Exception{
        double[] xs={-4096,4096,4096,-4096},zs={-4096,-4096,4096,4096};
        var table=ZoneDistanceTable.build(xs,zs,(x,z)->CampaignSingleZone.signedDistance(xs,zs,x,z));
        var guide=ContinentGuideBuilder.build(SEED,xs,zs).guideWithoutRivers();
        Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);var snapshot=TerrainWorldSnapshot.capture(owner,SEED);
        var loaded=PrivateTerrainFixture.load(pack);
        check(loaded.privateDensities()>0,"actual private density files loaded by real codec");
        var sampler=new ContinentTransitionSampler(vanilla,loaded.settings(),biomes,lookup.lookupOrThrow(Registries.NOISE),SEED,snapshot);
        var regional=ContinentWorldOverlay.combine(vanilla,loaded.settings(),sampler);
        ZoneTerrain.set(null);ContinentTerrain.set(null);
        int[][] points={{0,0},{-1,-1},{1000,1000},{4095,0},{4096,0},{4160,0},{4256,0},{4352,0},{-4097,-1},{-4161,-1},{-4257,-1},{-4353,-1},{8192,8192}};
        exact("actual-private-region",regional,HEIGHT,snapshot,points);
        var current=road(regional,HEIGHT,snapshot,false);current.column(4160,0,32);
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try{check(worker.submit(()->{try{current.column(4160,0,32);return false;}catch(IllegalStateException expected){return TerrainWorldSnapshot.bound()==null;}}).get(),"wrong owner rejected with scope restoration");}
        finally{worker.shutdownNow();}
        TerrainWorldSnapshot.end(owner);
        try{current.column(4160,0,32);throw new AssertionError("stale coarse cache reused");}catch(IllegalStateException expected){checks++;}
        check(TerrainWorldSnapshot.bound()==null,"stale scope restored");
        System.out.println("REGION real private recipe/guide/router/transition; wrong-thread/stale-world rejected");
    }
    private static void river(NoiseGeneratorSettings settings)throws Exception{
        Constructor<?> ctor=ContinentGuide.class.getDeclaredConstructors()[0];ctor.setAccessible(true);
        double[] xs={-1024,1024,1024,-1024},zs={-1024,-1024,1024,1024};
        // Explicit immutable river fixture: real guide lookup and river-surface code, no generated-world claim.
        var guide=(ContinentGuide)ctor.newInstance(SEED,xs,zs,-1024d,-1024d,64,64,32f,new float[4096],new float[4096],new float[4096],new float[4096],new float[4096],new float[4096],new float[]{-16,0,16},new float[]{0,0,0},new float[]{16,16,16},new float[]{100,100,100},new int[]{0,3});
        var table=ZoneDistanceTable.build(xs,zs,(x,z)->Math.max(Math.abs(x),Math.abs(z))-1024);
        Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);var snapshot=TerrainWorldSnapshot.capture(owner,SEED);
        exact("river-fixture",settings,HEIGHT,snapshot,new int[][]{{0,0},{-16,0},{0,7},{0,8},{0,9},{2048,2048}});
        var current=road(settings,HEIGHT,snapshot,false);check(current.column(0,0,32)[1]>=101&&ContinentSurface.riverWater(guide,0,8)==Integer.MIN_VALUE,"wet centre and dry exact bank retained");
        TerrainWorldSnapshot.end(owner);
        System.out.println("RIVER explicit immutable guide fixture exact original surface adjustment");
    }
    private static Object field(Object target,String name)throws Exception{
        Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);
    }
    private static long sparseBuilds(Object sampler)throws Exception{
        Method m=ContinentNativeColumns.class.getDeclaredMethod("builds");m.setAccessible(true);return (Long)m.invoke(sampler);
    }
    private static void finalGate(Path pack,NoiseGeneratorSettings vanilla)throws Exception{
        // This is a path/correctness review only; no new performance measurements.
        spacing(vanilla);
        Object noTableOwner=new Object();TerrainWorldSnapshot.begin(noTableOwner,SEED);TerrainWorldSnapshot.publish(noTableOwner,SEED,null,null);
        var noTable=TerrainWorldSnapshot.capture(noTableOwner,SEED);
        try{
            var before=road(vanilla,HEIGHT,noTable,true);var after=road(vanilla,HEIGHT,noTable,false);
            check(Arrays.equals(before.column(-17,19),after.column(-17,19,32)),"snapshot with no table retains exact result");
            check(field(after,"sparseColumns")!=null&&field(after,"columns")==null,"snapshot with no table permits single cell");
        }finally{TerrainWorldSnapshot.end(noTableOwner);}
        double[] xs={-4096,4096,4096,-4096},zs={-4096,-4096,4096,4096};
        var table=ZoneDistanceTable.build(xs,zs,(x,z)->CampaignSingleZone.signedDistance(xs,zs,x,z));
        var guide=ContinentGuideBuilder.build(SEED,xs,zs).guideWithoutRivers();
        Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);
        var snapshot=TerrainWorldSnapshot.capture(owner,SEED);var loaded=PrivateTerrainFixture.load(pack);
        var sampler=new ContinentTransitionSampler(vanilla,loaded.settings(),biomes,lookup.lookupOrThrow(Registries.NOISE),SEED,snapshot);
        var settings=ContinentWorldOverlay.combine(vanilla,loaded.settings(),sampler);ZoneTerrain.set(null);ContinentTerrain.set(null);
        var original=road(settings,HEIGHT,snapshot,true);var mixed=road(settings,HEIGHT,snapshot,false);
        // x,z,expectedFlag,expectedDistanceSign; these assert the fixture really exercises each branch.
        int[][] points={{0,0,1,-1},{3327,0,1,-1},{3328,0,0,-1},{3840,0,0,-1},{4080,0,0,-1},
                {4096,0,0,0},{4128,0,0,1},{4176,0,0,1},{4256,0,0,1},{4352,0,0,1},{4720,4720,1,1},{8192,8192,1,1},
                {-4097,-1,0,1},{-4177,-1,0,1}};
        try{
            for(int[] p:points){
                int x=p[0],z=p[1];double d=table.distance(x,z);boolean flagged=table.flagged(x,z),allowed=flagged&&d<0;
                check(flagged==(p[2]==1)&&Math.signum(d)==p[3],"final gate fixture category "+Arrays.toString(p));
                var fresh=road(settings,HEIGHT,snapshot,false);int[] want=original.column(x,z);
                for(int step:new int[]{32,16})check(Arrays.equals(want,fresh.column(x,z,step)),"final coarse exact "+x+","+z+" step="+step);
                check((field(fresh,"sparseColumns")!=null)==allowed,"only flagged interior creates sparse cache");
                check(field(fresh,"columns")==null,"excluded coarse positions use full column, not fine tile");
                Object priorSparse=field(mixed,"sparseColumns");long builds=priorSparse==null?0:sparseBuilds(priorSparse);
                check(Arrays.equals(want,mixed.column(x,z,32)),"interior then boundary/outside exact");
                if(!allowed){check(field(mixed,"sparseColumns")==priorSparse,"fallback keeps existing sparse identity");check(priorSparse==null||sparseBuilds(priorSparse)==builds,"fallback never samples existing sparse buffer");}
                for(int step:new int[]{2,8,0})check(Arrays.equals(want,fresh.column(x,z,step)),"fine/no-hint exact step="+step);
                check(field(fresh,"columns")!=null,"fine tile path retained even in excluded positions");
                check((field(fresh,"sparseColumns")!=null)==allowed,"fine/no-hint do not change sparse eligibility");
                check(TerrainWorldSnapshot.bound()==null,"gate path restores terrain scope");
                System.out.printf(Locale.ROOT,"GATE_POINT x=%d z=%d flagged=%s distance=%.1f weight=%.6f sparse=%s%n",x,z,flagged,d,ContinentRegion.weight(d),allowed);
            }
            int measured=0,warmed=0;
            // Check precisely the historical region benchmark coordinates, without resampling them.
            for(int round=-2;round<3;round++)for(int x=0;x<8;x++)for(int z=0;z<8;z++){
                int px=-3056+(round+2)*512+x*32,pz=-2032+z*32;
                check(table.flagged(px,pz)&&table.distance(px,pz)<0,"all previously measured interior points satisfy final gate");
                if(round<0)warmed++;else measured++;
            }
            System.out.println("GATE_HISTORICAL interiorMeasuredEligible="+measured+" interiorWarmupEligible="+warmed+"; original vanilla five 256-point rounds had terrain=null");
            ExecutorService worker=Executors.newSingleThreadExecutor();
            try{for(int[] p:new int[][]{{0,0},{4176,0}})for(int step:new int[]{32,8,2,0}){
                final int x=p[0],z=p[1],spacing=step;
                check(worker.submit(()->{try{mixed.column(x,z,spacing);return false;}catch(IllegalStateException expected){return TerrainWorldSnapshot.bound()==null;}}).get(),"wrong-owner guard retained on allowed/fallback/fine/no-hint");
            }}finally{worker.shutdownNow();}
        }finally{TerrainWorldSnapshot.end(owner);}
        for(int[] p:new int[][]{{0,0},{4176,0}})for(int step:new int[]{32,8,2,0}){
            boolean rejected=false;try{mixed.column(p[0],p[1],step);}catch(IllegalStateException expected){rejected=true;}
            check(rejected&&TerrainWorldSnapshot.bound()==null,"stale-world guard retained on all final dispatch paths");
        }
        System.out.println("FINAL_GATE_PASS checks="+checks+"; actual full production entry; no timing/performance rerun");
    }
    private record RegionCase(RoadTerrain terrain,ContinentTransitionSampler sampler) {}
    private static RegionCase regionCase(NoiseGeneratorSettings vanilla,NoiseGeneratorSettings continent,TerrainWorldSnapshot snapshot,boolean before)throws Exception{
        // Each side owns a distinct transition sampler, both native buffer sets, result memo, settings and RandomState.
        // Only the immutable recipe and snapshot are shared. The untimed priming point is outside the region.
        var sampler=new ContinentTransitionSampler(vanilla,continent,biomes,lookup.lookupOrThrow(Registries.NOISE),SEED,snapshot);
        var settings=ContinentWorldOverlay.combine(vanilla,continent,sampler);
        var terrain=road(settings,HEIGHT,snapshot,before);terrain.column(-1234,5678);
        check(sampler.cacheSize()==0&&sampler.sampleMisses()==0,"outside priming leaves transition cache cold");
        return new RegionCase(terrain,sampler);
    }
    private static void regionBenchmark(Path pack,NoiseGeneratorSettings vanilla)throws Exception{
        MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);
        double[] xs={-4096,4096,4096,-4096},zs={-4096,-4096,4096,4096};
        var table=ZoneDistanceTable.build(xs,zs,(x,z)->CampaignSingleZone.signedDistance(xs,zs,x,z));var guide=ContinentGuideBuilder.build(SEED,xs,zs).guideWithoutRivers();
        Object owner=new Object();TerrainWorldSnapshot.begin(owner,SEED);TerrainWorldSnapshot.publish(owner,SEED,table,guide,xs,zs);var snapshot=TerrainWorldSnapshot.capture(owner,SEED);
        var loaded=PrivateTerrainFixture.load(pack);ZoneTerrain.set(null);ContinentTerrain.set(null);
        try{
            for(String place:new String[]{"interior","transition"})for(int round=-2;round<3;round++){
                boolean transition=place.equals("transition");int nx=transition?4:8,nz=transition?16:8;int[][] p=new int[64][2];int i=0;
                int offset=(round+2)*512;for(int x=0;x<nx;x++)for(int z=0;z<nz;z++)p[i++]=new int[]{transition?4176+x*32:-3056+offset+x*32,transition?-1008+offset+z*32:-2032+z*32};
                for(int[] point:p){double weight=ContinentRegion.weight(table.distance(point[0],point[1]));check(transition?weight>0&&weight<1:weight==1,"label matches actual regional weight");}
                RegionCase before=regionCase(vanilla,loaded.settings(),snapshot,true),after=regionCase(vanilla,loaded.settings(),snapshot,false);
                check(before.sampler()!=after.sampler(),"distinct transition samplers");long[] a,b;
                if((round&1)==0){a=measure(before.terrain(),32,p);b=measure(after.terrain(),32,p);}else{b=measure(after.terrain(),32,p);a=measure(before.terrain(),32,p);}
                check(a[2]==b[2],"regional benchmark exact checksum "+place+" round="+round);
                System.out.printf(Locale.ROOT,"REGION_%s place=%s round=%d step=32 points=64 beforeCPUms=%.6f afterCPUms=%.6f beforeBytes=%d afterBytes=%d beforeCompileWallMs=%d afterCompileWallMs=%d beforeTransitionMisses=%d afterTransitionMisses=%d checksum=%d%n",round<0?"WARMUP":"BENCH",place,round,a[0]/1e6,b[0]/1e6,a[1],b[1],a[3],b[3],before.sampler().sampleMisses(),after.sampler().sampleMisses(),a[2]);
            }
        }finally{TerrainWorldSnapshot.end(owner);}
        System.out.println("REGION_BENCH_PASS checks="+checks+"; independent cold samplers/settings/RandomState, immutable recipe/snapshot shared");
    }
    private static int[][] points(int step,int side,int offset){int[][] result=new int[side*side][2];int i=0;for(int x=0;x<side;x++)for(int z=0;z<side;z++)result[i++]=new int[]{10000+offset+x*step,-10000+offset+z*step};return result;}
    private static long[] measure(RoadTerrain terrain,int step,int[][] points){
        long thread=Thread.currentThread().getId(),jit=JIT.getTotalCompilationTime(),cpu=MX.getCurrentThreadCpuTime(),bytes=MX.getThreadAllocatedBytes(thread),sum=0;
        for(int[] p:points){int[] v=terrain.column(p[0],p[1],step);sum=31*sum+v[0];sum=31*sum+v[1];}
        long c=MX.getCurrentThreadCpuTime()-cpu,b=MX.getThreadAllocatedBytes(thread)-bytes,j=JIT.getTotalCompilationTime()-jit;sink=sum;return new long[]{c,b,sum,j};
    }
    private static RoadTerrain primed(NoiseGeneratorSettings settings,boolean before)throws Exception{var r=road(settings,HEIGHT,null,before);r.column(-1234,5678);return r;}
    private static void benchmark(NoiseGeneratorSettings settings)throws Exception{
        MX.setThreadAllocatedMemoryEnabled(true);MX.setThreadCpuTimeEnabled(true);
        for(int warm=0;warm<8;warm++){
            int[][] p=points(32,16,warm*4096);var old=primed(settings,true);var current=primed(settings,false);long[] a,b;
            if((warm&1)==0){a=measure(old,32,p);b=measure(current,32,p);}else{b=measure(current,32,p);a=measure(old,32,p);}
            check(a[2]==b[2],"road warmup output exact");System.out.printf(Locale.ROOT,"WARMUP round=%d beforeCPUms=%.6f afterCPUms=%.6f beforeCompileWallMs=%d afterCompileWallMs=%d%n",warm,a[0]/1e6,b[0]/1e6,a[3],b[3]);
        }
        for(int step:new int[]{32,8,2})for(int round=0;round<5;round++){
            int[][] p=points(step,16,32768+round*4096);var old=primed(settings,true);var current=primed(settings,false);long[] a,b;
            if((round&1)==0){a=measure(old,step,p);b=measure(current,step,p);}else{b=measure(current,step,p);a=measure(old,step,p);}
            check(a[2]==b[2],"road cold checksum exact step="+step+" round="+round);
            System.out.printf(Locale.ROOT,"ROAD_BENCH mode=cold step=%d round=%d points=%d beforeCPUms=%.6f afterCPUms=%.6f beforeBytes=%d afterBytes=%d beforeCompileWallMs=%d afterCompileWallMs=%d checksum=%d%n",step,round,p.length,a[0]/1e6,b[0]/1e6,a[1],b[1],a[3],b[3],a[2]);
        }
        // Direct cache-hit cost only. RoadHeights memo normally handles repeated coordinates before this layer.
        for(int step:new int[]{32,8,2}){
            int[][] p=new int[256][2];for(int[] v:p){v[0]=-17;v[1]=19;}
            var old=primed(settings,true);var current=primed(settings,false);old.column(-17,19,step);current.column(-17,19,step);
            long[] a=measure(old,step,p),b=measure(current,step,p);check(a[2]==b[2],"road same-cell hot exact");
            System.out.printf(Locale.ROOT,"ROAD_BENCH mode=same-cell-hit step=%d points=256 beforeCPUms=%.6f afterCPUms=%.6f beforeBytes=%d afterBytes=%d%n",step,a[0]/1e6,b[0]/1e6,a[1],b[1]);
        }
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();
        if(Arrays.asList(args).contains("--air-only")){
            Field f=Bootstrap.class.getDeclaredField("isBootstrapped");f.setAccessible(true);f.setBoolean(null,true);
            try{airSolid=Registry.register(BuiltInRegistries.BLOCK,new net.minecraft.resources.ResourceLocation("road_review","air_solid"),new Block(BlockBehaviour.Properties.of().air().forceSolidOn()));}finally{f.setBoolean(null,false);}
        }
        Bootstrap.bootStrap();for(var b:BuiltInRegistries.BLOCK)for(var s:b.getStateDefinition().getPossibleStates())s.initCache();
        check(Blocks.STONE.defaultBlockState().blocksMotion()&&!Blocks.WATER.defaultBlockState().blocksMotion(),"real initialized block states");
        lookup=VanillaRegistries.createLookup();biomes=new FixedBiomeSource(lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS));var overworld=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        if(Arrays.asList(args).contains("--air-only")){airSolid(overworld);System.out.println("ROAD_AIR_PASS checks="+checks);return;}
        if(Arrays.asList(args).contains("--region-bench")){regionBenchmark(Path.of(args[0]),overworld);return;}
        if(Arrays.asList(args).contains("--gate-only")){finalGate(Path.of(args[0]),overworld);return;}
        if(!Arrays.asList(args).contains("--bench-only")){
            for(var key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.LARGE_BIOMES,NoiseGeneratorSettings.AMPLIFIED,NoiseGeneratorSettings.NETHER,NoiseGeneratorSettings.END,NoiseGeneratorSettings.CAVES,NoiseGeneratorSettings.FLOATING_ISLANDS)){
                var s=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();var n=s.noiseSettings();int[][] p={{0,0},{-1,-1},{-17,15},{31,-32},{8861,13295}};
                exact(key.location().getPath(),s,LevelHeightAccessor.create(n.minY(),n.height()),null,p);
                exact(key.location().getPath()+"-clip",s,LevelHeightAccessor.create(n.minY()+16,64),null,p);
                exact(key.location().getPath()+"-empty",s,LevelHeightAccessor.create(n.minY(),0),null,p);
            }
            spacing(overworld);regional(Path.of(args[0]),overworld);river(overworld);
        }
        if(!Arrays.asList(args).contains("--checks-only"))benchmark(overworld);
        System.out.println("ROAD_ENTRY_PASS checks="+checks+"; actual complete production methods; capture link fixtures fail if called; no game/Mixin launch");
    }
}
