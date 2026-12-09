import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Independent actual-production combine/sampler tests; official outer presets are not the user's unavailable islands pack. */
public final class ProductionTransitionReview {
    static final long SEED=12345;
    static final LevelHeightAccessor HEIGHT=LevelHeightAccessor.create(-64,384);
    static final Object OWNER=new Object();
    static ZoneDistanceTable table;
    static TerrainWorldSnapshot snapshot;
    static double[] xs,zs;
    static long checks,nativeColumns;
    static void check(boolean ok,String text){checks++;if(!ok)throw new AssertionError(text);}
    static void bits(double a,double b,String text){check(Double.doubleToLongBits(a)==Double.doubleToLongBits(b),text+" "+a+" != "+b);}
    static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);}

    static final class Gen {
        final String name;final NoiseBasedChunkGenerator generator;final RandomState state;final boolean scope;
        final Map<Long,Integer> tops=new HashMap<>();
        Gen(String name,NoiseGeneratorSettings settings,HolderLookup.Provider provider,boolean scope){
            this.name=name;this.scope=scope;
            try(TerrainWorldScope ignored=TerrainWorldSnapshot.bind(snapshot)){
                state=RandomState.create(settings,provider.lookupOrThrow(Registries.NOISE),SEED);
                generator=new NoiseBasedChunkGenerator(biomes(provider),Holder.direct(settings));
            }
        }
        int top(int x,int z){
            return tops.computeIfAbsent(key(x,z),unused->{
                try(TerrainWorldScope ignored=scope?TerrainWorldSnapshot.bind(snapshot):null){
                    return generator.getBaseHeight(x,z,Heightmap.Types.OCEAN_FLOOR_WG,HEIGHT,state)-1;
                }
            });
        }
        NoiseColumn column(int x,int z){
            nativeColumns++;
            try(TerrainWorldScope ignored=scope?TerrainWorldSnapshot.bind(snapshot):null){
                return generator.getBaseColumn(x,z,HEIGHT,state);
            }
        }
    }
    static BiomeSource biomes(HolderLookup.Provider provider){
        return MultiNoiseBiomeSource.createFromPreset(provider.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD));
    }
    static int solidTop(NoiseColumn c){for(int y=319;y>=-64;y--)if(solid(c.getBlock(y)))return y;return -65;}
    static boolean solid(BlockState s){return !s.isAir()&&s.getFluidState().isEmpty();}
    static int fluidTop(NoiseColumn c){for(int y=319;y>=-64;y--)if(!c.getBlock(y).getFluidState().isEmpty())return y;return -65;}
    static boolean cap(Gen g,int x,int z,NoiseColumn c){
        int top=solidTop(c);if(top<=66)return false;int y=top;
        while(y>63&&solid(c.getBlock(y)))y--;
        int airTop=y;while(y>63&&c.getBlock(y).isAir())y--;
        if(airTop-y<2)return false;
        int min=Math.min(Math.min(g.top(x+1,z),g.top(x-1,z)),Math.min(g.top(x,z+1),g.top(x,z-1)));
        return airTop>min;
    }
    static DensityFunction[] functions(NoiseRouter r){
        return new DensityFunction[]{r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),
                r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),r.initialDensityWithoutJaggedness(),
                r.finalDensity(),r.veinToggle(),r.veinRidged(),r.veinGap()};
    }
    static NoiseGeneratorSettings copy(NoiseGeneratorSettings s,NoiseRouter r){
        return new NoiseGeneratorSettings(s.noiseSettings(),s.defaultBlock(),s.defaultFluid(),r,s.surfaceRule(),s.spawnTarget(),
                s.seaLevel(),s.disableMobGeneration(),s.isAquifersEnabled(),s.oreVeinsEnabled(),s.useLegacyRandomSource());
    }
    static NoiseRouter withFinal(NoiseRouter r,DensityFunction f){
        return new NoiseRouter(r.barrierNoise(),r.fluidLevelFloodednessNoise(),r.fluidLevelSpreadNoise(),r.lavaNoise(),
                r.temperature(),r.vegetation(),r.continents(),r.erosion(),r.depth(),r.ridges(),
                r.initialDensityWithoutJaggedness(),f,r.veinToggle(),r.veinRidged(),r.veinGap());
    }
    static List<int[]> boundary(boolean outer){
        List<int[]> out=new ArrayList<>();Set<Long> seen=new HashSet<>();
        for(int e=0;e<xs.length;e++){
            int next=(e+1)%xs.length;double dx=xs[next]-xs[e],dz=zs[next]-zs[e],length=Math.hypot(dx,dz);
            double nx=-dz/length,nz=dx/length,mx=(xs[e]+xs[next])/2,mz=(zs[e]+zs[next])/2;
            if(CampaignSingleZone.signedDistance(xs,zs,mx+nx*128,mz+nz*128)<0){nx=-nx;nz=-nz;}
            for(double along:new double[]{.25,.5,.75})for(double distance:outer?new double[]{240.25,244,248,256,272}:new double[]{0,32,63.75}){
                int xx=(int)Math.round(xs[e]+dx*along+nx*distance),zz=(int)Math.round(zs[e]+dz*along+nz*distance);
                int bx=xx,bz=zz;double best=Double.POSITIVE_INFINITY;
                for(int ax=-2;ax<=2;ax++)for(int az=-2;az<=2;az++){
                    double d=table.distance(xx+ax,zz+az);
                    if((outer&&d<240)||(!outer&&d>64))continue;
                    double error=Math.abs(d-distance);
                    if(error<best){best=error;bx=xx+ax;bz=zz+az;}
                }
                if(Double.isFinite(best)&&seen.add(key(bx,bz)))out.add(new int[]{bx,bz});
            }
        }
        return out;
    }
    static void endpoints(Gen original,Gen inner,Gen mixed,ContinentTransitionSampler sampler,Path out)throws Exception{
        int different=0,fluidDifferent=0,columns=0;long before=sampler.sampleMisses();
        try(PrintWriter log=new PrintWriter(Files.newBufferedWriter(out.resolve(original.name+"-endpoint-differences.tsv")))){
            log.println("x\tz\ty\tdistance\treference\tactual");
            for(boolean outer:new boolean[]{true,false})for(int[] p:boundary(outer)){
                int x=p[0],z=p[1];Gen ref=outer?original:inner;
                DensityFunction[] a=functions(ref.state.router()),b=functions(mixed.state.router());
                for(int y:new int[]{-64,-16,0,63,100,180,255,319}){
                    var c=new DensityFunction.SinglePointContext(x,y,z);
                    try(TerrainWorldScope ignored=TerrainWorldSnapshot.bind(snapshot)){
                        for(int i=0;i<a.length;i++)bits(a[i].compute(c),b[i].compute(c),"endpoint density "+outer+" "+i+" "+x+","+y+","+z);
                    }
                }
                NoiseColumn aCol=ref.column(x,z),bCol=mixed.column(x,z);columns++;
                for(int y=-64;y<320;y++){
                    BlockState aa=aCol.getBlock(y),bb=bCol.getBlock(y);
                    checks++;
                    if(aa!=bb){
                        different++;if(!aa.getFluidState().isEmpty()||!bb.getFluidState().isEmpty())fluidDifferent++;
                        if(different<=200)log.printf(Locale.ROOT,"%d\t%d\t%d\t%.6f\t%s\t%s%n",x,z,y,table.distance(x,z),aa,bb);
                    }
                }
                check(ref.top(x,z)==mixed.top(x,z),"endpoint native ground height "+x+","+z);
            }
        }
        System.out.printf("ENDPOINT outer=%s columns=%d blockDifferences=%d fluidDifferences=%d auxiliaryNativePairs=%d%n",
                original.name,columns,different,fluidDifferent,sampler.sampleMisses()-before);
        check(different==0,"whole native endpoint columns must match original/core; see difference TSV");
    }
    static void windows(Gen original,Gen inner,Gen mixed,ContinentTransitionSampler sampler,Path out)throws Exception{
        int[][] centers=original.name.equals("overworld")?new int[][]{{-33175,3825},{-32781,2761}}:new int[][]{{-32213,11177},{-31519,2545}};
        int caps=0,maxExtra=0,columns=0,highFluid=0;long before=sampler.sampleMisses();
        for(int[] center:centers){
            for(int dx=-8;dx<=8;dx++)for(int dz=-8;dz<=8;dz++){
                int x=center[0]+dx,z=center[1]+dz;NoiseColumn c=mixed.column(x,z);columns++;
                check(table.distance(x,z)>64&&table.distance(x,z)<240,"counterexample window remains in band");
                int h=solidTop(c);check(h==mixed.top(x,z),"native column and native ground height agree");
                if(cap(mixed,x,z,c))caps++;
                if(fluidTop(c)>Math.max(63,h))highFluid++;
                int a=original.top(x,z),b=inner.top(x,z);
                for(int[] offset:new int[][]{{1,0},{0,1}}){
                    int xx=x+offset[0],zz=z+offset[1];
                    maxExtra=Math.max(maxExtra,Math.abs(mixed.top(xx,zz)-h)-Math.max(Math.abs(original.top(xx,zz)-a),Math.abs(inner.top(xx,zz)-b)));
                }
            }
            int x=center[0],z=center[1];
            System.out.printf(Locale.ROOT,"WITNESS outer=%s x=%d z=%d d=%.6f originalTop=%d innerTop=%d actualTop=%d visibleCap=%s%n",
                    original.name,x,z,table.distance(x,z),original.top(x,z),inner.top(x,z),mixed.top(x,z),cap(mixed,x,z,mixed.column(x,z)));
        }
        System.out.printf("WINDOWS outer=%s columns=%d visibleTopCaps=%d maxAddedNeighbourStep=%d fluidAboveGroundAndSea=%d nativePairs=%d%n",
                original.name,columns,caps,maxExtra,highFluid,sampler.sampleMisses()-before);
        check(caps==0,"no new exposed top shell in four regression windows");
        check(maxExtra<=8,"no blend-created giant adjacent height jump");
        check(highFluid==0,"no hanging high water above monotone ground and sea");
    }
    static final class Blocking implements DensityFunction{
        final DensityFunction argument;final CountDownLatch entered,release;final AtomicBoolean once;
        Blocking(DensityFunction a,CountDownLatch e,CountDownLatch r,AtomicBoolean o){argument=a;entered=e;release=r;once=o;}
        public double compute(FunctionContext c){
            if(once.compareAndSet(false,true)){entered.countDown();try{if(!release.await(10,TimeUnit.SECONDS))throw new AssertionError("blocked sampler timeout");}
                catch(InterruptedException e){Thread.currentThread().interrupt();throw new RuntimeException(e);}}
            return argument.compute(c);
        }
        public void fillArray(double[] a,ContextProvider p){p.fillAllDirectly(a,this);}
        public DensityFunction mapAll(Visitor v){return v.apply(new Blocking(argument.mapAll(v),entered,release,once));}
        public double minValue(){return argument.minValue();}public double maxValue(){return argument.maxValue();}
        public KeyDispatchDataCodec<? extends DensityFunction> codec(){throw new UnsupportedOperationException("test synchronization only");}
    }
    static void cacheAndEpoch(NoiseGeneratorSettings original,NoiseGeneratorSettings continent,HolderLookup.Provider p)throws Exception{
        var noises=p.lookupOrThrow(Registries.NOISE);
        var sampler=new ContinentTransitionSampler(original,continent,biomes(p),noises,SEED,snapshot);
        var combined=ContinentWorldOverlay.combine(original,continent,sampler);
        RandomState state=RandomState.create(combined,noises,SEED);
        int x=-33175,z=3825;long before=sampler.sampleMisses();
        for(int y=-64;y<320;y++)state.router().initialDensityWithoutJaggedness().compute(new DensityFunction.SinglePointContext(x,y,z));
        check(sampler.sampleMisses()==before,"FINAL-only: INITIAL never starts native height sampling");
        double last=Double.POSITIVE_INFINITY;
        for(int y=-64;y<320;y++){
            double value=state.router().finalDensity().compute(new DensityFunction.SinglePointContext(x,y,z));
            check(value<=last,"actual FINAL monotone over height");last=value;
        }
        check(sampler.sampleMisses()-before==1,"384 FINAL y samples share exactly one native branch-height pair");
        for(int i=0;i<2051;i++)sampler.height(x+i%64,z+i/64);
        check(sampler.cacheSize()==ContinentTransitionSampler.CACHE_CAPACITY,"cache remains exactly bounded at 2048");
        long count=sampler.sampleMisses();sampler.height(x+2050%64,z+2050/64);
        check(sampler.sampleMisses()==count,"recent cache hit has no extra native pair");
        sampler.height(x,z);check(sampler.sampleMisses()==count+1,"evicted first pair resampled exactly once");
        System.out.printf("CACHE capacity=%d size=%d nativePairs=%d INITIAL_nativePairs=0 repeatedFinalYs=384%n",
                ContinentTransitionSampler.CACHE_CAPACITY,sampler.cacheSize(),sampler.sampleMisses());

        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicBoolean once=new AtomicBoolean();
        var blocking=copy(original,withFinal(original.noiseRouter(),new Blocking(original.noiseRouter().finalDensity(),entered,release,once)));
        var stale=new ContinentTransitionSampler(blocking,continent,biomes(p),noises,SEED,snapshot);
        ExecutorService worker=Executors.newSingleThreadExecutor();
        Future<Double> pending=worker.submit(()->stale.height(x,z));
        try{
            check(entered.await(10,TimeUnit.SECONDS),"actual native sample entered on worker");
            Object replacement=new Object();TerrainWorldSnapshot.begin(replacement,SEED);release.countDown();
            boolean cancelled=false;
            try{pending.get(15,TimeUnit.SECONDS);}catch(ExecutionException e){cancelled=e.getCause() instanceof CancellationException;}
            check(cancelled,"world switch during actual native sample cancels stale result");
            check(stale.cacheSize()==0,"stale calculation cannot enter cache");
            TerrainWorldSnapshot.publish(replacement,SEED,null,null);
            TerrainWorldSnapshot disabled=TerrainWorldSnapshot.capture(replacement,SEED);
            boolean rejected=false;
            try{new ContinentTransitionSampler(original,continent,biomes(p),noises,SEED,disabled);}catch(IllegalArgumentException expected){rejected=true;}
            check(rejected,"disabled/no-zone snapshot cannot create regional sampler");
            try(TerrainWorldScope ignored=TerrainWorldSnapshot.bind(disabled)){
                check(!ContinentRegion.full(x,z)&&!ContinentRegion.affected(x,z),"no-zone scope disables spatial hooks");
            }
            TerrainWorldSnapshot.end(replacement);
        }finally{release.countDown();worker.shutdownNow();}
        System.out.println("EPOCH actualNativeWorkerCancelled=true staleCacheSize=0 noZoneSamplerRejected=true");
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();long started=System.nanoTime();
        var shape=CampaignSingleZone.shape(SEED);xs=shape.xs();zs=shape.zs();
        table=ZoneDistanceTable.build(xs,zs,(x,z)->CampaignSingleZone.signedDistance(xs,zs,x,z));
        ContinentGuide guide;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[1]))))){guide=ContinentGuide.read(in);}
        check(guide!=null&&guide.matches(SEED,xs,zs),"actual saved v2 guide matches seed/polygon");
        TerrainWorldSnapshot.begin(OWNER,SEED);TerrainWorldSnapshot.publish(OWNER,SEED,table,guide,xs,zs,1234L);
        snapshot=TerrainWorldSnapshot.capture(OWNER,SEED);
        ZoneTerrain.set(null);ContinentTerrain.set(null); // catches accidental dependence on mutable global inputs
        var loaded=PrivateTerrainFixture.load(Path.of(args[0]));
        check(loaded.privateDensities()==19,"actual private 19-density closure decoded");
        var vanilla=VanillaRegistries.createLookup();Path out=Path.of(args[2]);
        Gen inner=new Gen("private-TERR2-v2",loaded.settings(),loaded.provider(),true);
        NoiseGeneratorSettings lastOriginal=null;
        System.out.println("PRODUCTION actualCombine=true actualSampler=true actualPrivateJson=true globalInputsCleared=true userIslandsPack=false");
        for(ResourceKey<NoiseGeneratorSettings> key:List.of(NoiseGeneratorSettings.OVERWORLD,NoiseGeneratorSettings.AMPLIFIED)){
            NoiseGeneratorSettings original=vanilla.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(key).value();lastOriginal=original;
            var sampler=new ContinentTransitionSampler(original,loaded.settings(),biomes(vanilla),vanilla.lookupOrThrow(Registries.NOISE),SEED,snapshot);
            NoiseGeneratorSettings combined=ContinentWorldOverlay.combine(original,loaded.settings(),sampler);
            check(combined.noiseSettings()==original.noiseSettings()&&combined.surfaceRule()==original.surfaceRule()
                    &&combined.spawnTarget()==original.spawnTarget()&&combined.defaultFluid()==original.defaultFluid()
                    &&combined.defaultBlock()==original.defaultBlock(),"original non-router settings remain the exact objects");
            Gen outer=new Gen(key.location().getPath(),original,vanilla,false),mixed=new Gen(outer.name+"+production",combined,vanilla,false);
            windows(outer,inner,mixed,sampler,out);
            endpoints(outer,inner,mixed,sampler,out);
        }
        cacheAndEpoch(lastOriginal,loaded.settings(),vanilla);
        System.out.printf(Locale.ROOT,"PASS productionTransition checks=%d nativeColumns=%d elapsedSeconds=%.3f sourceTarget17=true ForgeBoot=false actualIslandsPack=false%n",
                checks,nativeColumns,(System.nanoTime()-started)/1e9);
    }
}

