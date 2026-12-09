import com.yourname.radaraddon.campaign.CampaignSingleZone;
import com.yourname.radaraddon.worldgen.continent.*;
import com.yourname.radaraddon.worldgen.zone.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Tests actual production native buffers against fresh vanilla getBaseHeight, not a copied scan/cache. */
public final class NativeHeightCacheReview {
    static final AtomicLong checks=new AtomicLong();
    static Constructor<?> constructor;
    static Method top,count,builds;
    static int capacity;
    static void initializeApi() throws Exception {
        Class<?> type=Class.forName("com.yourname.radaraddon.worldgen.continent.ContinentNativeColumns");
        constructor=type.getDeclaredConstructor(NoiseGeneratorSettings.class,RandomState.class,LevelHeightAccessor.class);constructor.setAccessible(true);
        top=type.getDeclaredMethod("top",int.class,int.class);top.setAccessible(true);
        count=type.getDeclaredMethod("bufferCount");count.setAccessible(true);
        builds=type.getDeclaredMethod("builds");builds.setAccessible(true);
        Field cap=type.getDeclaredField("BUFFER_CAPACITY");cap.setAccessible(true);capacity=(int)cap.get(null);
    }
    static void check(boolean ok,String text){checks.incrementAndGet();if(!ok)throw new AssertionError(text);}
    static Object construct(NoiseGeneratorSettings settings,RandomState state,LevelHeightAccessor height)throws Exception{
        return constructor.newInstance(settings,state,height);
    }
    static int at(Object object,int x,int z){
        try(TerrainWorldScope ignored=TerrainWorldSnapshot.bind(ProductionTransitionReview.snapshot)){
            return (int)top.invoke(object,x,z);
        }catch(InvocationTargetException wrapped){
            if(wrapped.getCause() instanceof RuntimeException e)throw e;
            if(wrapped.getCause() instanceof Error e)throw e;
            throw new RuntimeException(wrapped.getCause());
        }catch(ReflectiveOperationException e){throw new RuntimeException(e);}
    }
    static int count(Object object)throws Exception{return (int)count.invoke(object);}
    static long builds(Object object)throws Exception{return (long)builds.invoke(object);}
    static List<int[]> points(){
        List<int[]> points=new ArrayList<>();Set<Long> used=new HashSet<>();
        int[][] starts={{-33184,3824},{-32784,2752},{-32224,11168},{-31520,2544},{-19664,12096},{-25600,7120},{-23152,13648},{-16,-16},{0,0}};
        int[] order={15,0,7,4,3,12,8,1,14,5,11,2,13,6,10,9};
        for(int[] base:starts)for(int k=0;k<64;k++){
            int x=base[0]+order[k%16],z=base[1]+order[(k/16*5+k*3)%16];
            if(used.add(ProductionTransitionReview.key(x,z)))points.add(new int[]{x,z});
        }
        for(int x:new int[]{-17,-16,-15,-1,0,1,15,16,17})for(int z:new int[]{-17,-16,-15,-1,0,1,15,16,17})
            if(used.add(ProductionTransitionReview.key(x,z)))points.add(new int[]{x,z});
        return points;
    }
    static void exact(String name,NoiseGeneratorSettings settings,HolderLookup.Provider provider,boolean scope)throws Exception{
        var oracle=new ProductionTransitionReview.Gen(name,settings,provider,scope);
        Object cache=construct(settings,oracle.state,ProductionTransitionReview.HEIGHT);
        List<int[]> points=points();
        Map<Long,Integer> expected=new HashMap<>();
        for(int[] p:points)expected.put(ProductionTransitionReview.key(p[0],p[1]),oracle.top(p[0],p[1]));
        for(int round=0;round<3;round++){
            Collections.shuffle(points,new Random(991L+round));
            for(int[] p:points)check(at(cache,p[0],p[1])==expected.get(ProductionTransitionReview.key(p[0],p[1])),
                    name+" shuffled native mismatch "+Arrays.toString(p)+" round "+round);
        }
        check(count(cache)<=capacity,"native buffer LRU bound");
        long warm=builds(cache);
        for(int[] p:points)at(cache,p[0],p[1]);
        check(builds(cache)==warm,"all repeated points within current buffers do not rebuild graph");
        int x=-33175,z=3825;
        for(int k=0;k<capacity+3;k++){
            int xx=x+k*32;
            check(at(cache,xx,z)==oracle.top(xx,z),name+" eviction-stream native mismatch");
            check(count(cache)<=capacity,"LRU bounded throughout eviction");
        }
        long before=builds(cache);
        check(at(cache,x,z)==oracle.top(x,z),name+" evicted negative tile rebuilt accurately");
        check(builds(cache)==before+1,"evicted buffer constructed once");

        // One helper shared by four actual threads; each mutable NoiseChunk remains in its own thread.
        Object concurrent=construct(settings,oracle.state,ProductionTransitionReview.HEIGHT);
        at(concurrent,points.get(0)[0],points.get(0)[1]);
        check(count(concurrent)==1,"main thread owns one initial buffer");
        ExecutorService workers=Executors.newFixedThreadPool(4);CyclicBarrier barrier=new CyclicBarrier(4);
        List<Future<Integer>> tasks=new ArrayList<>();
        for(int t=0;t<4;t++){
            final int thread=t;
            tasks.add(workers.submit(()->{
                List<int[]> local=new ArrayList<>(points);Collections.shuffle(local,new Random(121+thread));barrier.await();
                for(int[] p:local)check(at(concurrent,p[0],p[1])==expected.get(ProductionTransitionReview.key(p[0],p[1])),name+" concurrent native mismatch");
                return count(concurrent);
            }));
        }
        try{for(Future<Integer> task:tasks)check(task.get(60,TimeUnit.SECONDS)<=capacity,"each thread cache bounded");}
        finally{workers.shutdownNow();}
        check(count(concurrent)==1,"worker caches did not mutate main thread cache");
        System.out.printf("NATIVE_EXACT name=%s uniquePoints=%d repeatedAndShuffled=%d concurrentWorkers=4 mainBuffers=%d evictionCapacity=%d builds=%d%n",
                name,points.size(),points.size()*3,count(cache),capacity,builds(cache));
    }
    static final class DeliberateFailure extends RuntimeException {}
    static final class Shape implements DensityFunction{
        final AtomicInteger failure;
        final AtomicInteger countdown;
        final Runnable beforeFailure;
        Shape(AtomicInteger failure){this(failure,new AtomicInteger(),()->{});}
        Shape(AtomicInteger failure,AtomicInteger countdown,Runnable beforeFailure){this.failure=failure;this.countdown=countdown;this.beforeFailure=beforeFailure;}
        @Override public double compute(FunctionContext c){
            int fail=countdown.get()>0&&countdown.decrementAndGet()>0?0:failure.getAndSet(0);
            if(fail!=0)beforeFailure.run();
            if(fail==1)throw new DeliberateFailure();
            if(fail==2)throw new AssertionError("intentional native-buffer test failure");
            int slot=Math.floorMod(c.blockX()+c.blockZ()*3,7);
            int height=slot==0?319:slot==1?-65:40+Math.floorMod(c.blockX()*11+c.blockZ()*5,250);
            return c.blockY()<=height?1:-1;
        }
        @Override public void fillArray(double[] a,ContextProvider p){p.fillAllDirectly(a,this);}
        @Override public DensityFunction mapAll(Visitor visitor){return visitor.apply(this);}
        @Override public double minValue(){return -1;}@Override public double maxValue(){return 1;}
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec(){throw new UnsupportedOperationException("test density only");}
    }
    static NoiseGeneratorSettings shape(NoiseGeneratorSettings original,DensityFunction function){
        return new NoiseGeneratorSettings(original.noiseSettings(),original.defaultBlock(),original.defaultFluid(),
                ProductionTransitionReview.withFinal(original.noiseRouter(),function),original.surfaceRule(),original.spawnTarget(),
                original.seaLevel(),original.disableMobGeneration(),false,false,original.useLegacyRandomSource());
    }
    static void failureRecovery(NoiseGeneratorSettings original,HolderLookup.Provider provider)throws Exception{
        AtomicInteger failure=new AtomicInteger();
        NoiseGeneratorSettings settings=shape(original,DensityFunctions.cacheOnce(new Shape(failure)));
        var oracle=new ProductionTransitionReview.Gen("throw-once-cache-once",settings,provider,false);
        Object cache=construct(settings,oracle.state,ProductionTransitionReview.HEIGHT);
        at(cache,0,0);int baseline=count(cache);
        for(int type:new int[]{1,2}){
            int x=type*32,z=-33;int expected=oracle.top(x,z);
            long before=builds(cache);failure.set(type);boolean caught=false;
            try{at(cache,x,z);}catch(DeliberateFailure intended){caught=type==1;}
            catch(AssertionError intended){caught=type==2&&intended.getMessage().contains("intentional");}
            check(caught,"density failure propagated");
            check(count(cache)==baseline,"failed buffer removed, intact buffers retained");
            check(at(cache,x,z)==expected,"failed buffer rebuilt to exact native result");
            check(builds(cache)==before+2,"failed buffer not reused on retry");
            baseline++;
        }
        // New batch optimization can fail after some of its sixteen top values have already been cached.
        AtomicInteger delayedFailure=new AtomicInteger(),countdown=new AtomicInteger(),filledBeforeFailure=new AtomicInteger();
        Object[] handle=new Object[1];
        Runnable observePartial=()->{
            try {
                Field local=handle[0].getClass().getDeclaredField("buffers");local.setAccessible(true);
                Map<?,?> buffers=(Map<?,?>)((ThreadLocal<?>)local.get(handle[0])).get();
                for(Object value:buffers.values()) {
                    Field tops=value.getClass().getDeclaredField("tops");tops.setAccessible(true);
                    for(int n:(int[])tops.get(value))if(n!=Integer.MIN_VALUE)filledBeforeFailure.incrementAndGet();
                }
            }catch(ReflectiveOperationException error){throw new RuntimeException(error);}
        };
        NoiseGeneratorSettings delayed=shape(original,DensityFunctions.cacheOnce(new Shape(delayedFailure,countdown,observePartial)));
        var delayedOracle=new ProductionTransitionReview.Gen("partial-batch-failure",delayed,provider,false);
        Object partial=construct(delayed,delayedOracle.state,ProductionTransitionReview.HEIGHT);handle[0]=partial;
        int expected=delayedOracle.top(-16,-16);countdown.set(129);delayedFailure.set(1);boolean caught=false;
        try{at(partial,-16,-16);}catch(DeliberateFailure intended){caught=true;}
        check(caught&&filledBeforeFailure.get()>0,"injected failure occurs after batch has stored real top results");
        check(count(partial)==0,"partially completed batch buffer discarded entirely");
        check(at(partial,-16,-16)==expected,"retry after partial batch exactly matches native");
        check(builds(partial)==2,"partial-batch retry constructs fresh native buffer");
        System.out.println("FAILURE_RECOVERY runtimeExceptionAndErrorDiscard=true retryMatchesNative=true");
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();long started=System.nanoTime();
        initializeApi();
        var shape=CampaignSingleZone.shape(ProductionTransitionReview.SEED);
        ProductionTransitionReview.xs=shape.xs();ProductionTransitionReview.zs=shape.zs();
        ProductionTransitionReview.table=ZoneDistanceTable.build(shape.xs(),shape.zs(),
                (x,z)->CampaignSingleZone.signedDistance(shape.xs(),shape.zs(),x,z));
        ContinentGuide guide;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(Path.of(args[1]))))){guide=ContinentGuide.read(in);}
        check(guide!=null&&guide.matches(ProductionTransitionReview.SEED,shape.xs(),shape.zs()),"matching actual saved guide");
        TerrainWorldSnapshot.begin(ProductionTransitionReview.OWNER,ProductionTransitionReview.SEED);
        TerrainWorldSnapshot.publish(ProductionTransitionReview.OWNER,ProductionTransitionReview.SEED,ProductionTransitionReview.table,guide,shape.xs(),shape.zs(),1234);
        ProductionTransitionReview.snapshot=TerrainWorldSnapshot.capture(ProductionTransitionReview.OWNER,ProductionTransitionReview.SEED);
        ZoneTerrain.set(null);ContinentTerrain.set(null);
        var privatePack=PrivateTerrainFixture.load(Path.of(args[0]));var vanilla=VanillaRegistries.createLookup();
        NoiseGeneratorSettings original=vanilla.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD).value();
        exact("official-overworld",original,vanilla,false);
        exact("official-amplified",vanilla.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.AMPLIFIED).value(),vanilla,false);
        exact("private-TERR2-v2",privatePack.settings(),privatePack.provider(),true);
        exact("adversarial-cache-once",shape(original,DensityFunctions.cacheOnce(new Shape(new AtomicInteger()))),vanilla,false);
        exact("adversarial-interpolated-cache-once",shape(original,DensityFunctions.interpolated(DensityFunctions.cacheOnce(new Shape(new AtomicInteger())))),vanilla,false);
        failureRecovery(original,vanilla);
        // The sampler integration is checked separately after the implementation owner connects the new helper.
        System.out.printf(Locale.ROOT,"PASS nativeCache checks=%d elapsedSeconds=%.3f actualProductionHelpers=true actualNativeOracle=true samplerIntegration=false ForgeBoot=false%n",
                checks.get(),(System.nanoTime()-started)/1e9);
    }
}

