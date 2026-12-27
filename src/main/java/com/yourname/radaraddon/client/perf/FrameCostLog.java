package com.yourname.radaraddon.client.perf;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;

/** Bounded 10 s windows of active gameplay. No per-frame strings, stack walks or disk writes. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class FrameCostLog {
    private static final boolean OFF=Boolean.getBoolean("radaraddon.disableFrameCostLog");
    private static final int[] bins=new int[1001];
    private static final AtomicLong longestTick=new AtomicLong();
    private static volatile long tickStart;
    private static long last, elapsed, worst, blockNs, uploadNs, uploadBytes, streamBytes, streamNs;
    private static int partBatches;
    public static void partBatch() { if (last != 0) partBatches++; }
    private static int frames,slow,hit,miss,streamDraws,streamBusy,largeStreams;
    private static int namedMax, streamMax, expandedDraws;
    private static long plainBytes, plainNs, eligibleBytes, deferredBytes, excludedBytes;
    private static int sortedDraws, triangleDraws;
    private static long mixedBytes;
    static void mixedStream(boolean triangle, int bytes) {
        if (last == 0) return;
        if (triangle) triangleDraws++; else sortedDraws++;
        mixedBytes += bytes;
    }
    private static int smallDraws, mediumDraws, jointCalls, jointCount;
    private static long jointFaces;
    public static void joints(int instances,int faces){
        if(last==0)return;
        jointCalls++;
        jointCount+=instances;
        jointFaces+=(long)instances*faces;
    }
    static void streamCandidate(int bytes){if(last!=0)eligibleBytes+=bytes;}
    static void streamDeferred(int bytes){if(last!=0)deferredBytes+=bytes;}
    static void streamExcluded(int bytes){if(last!=0)excludedBytes+=bytes;}
    public static void plain(long start,int bytes){
        if(start==0)return;
        long ns=System.nanoTime()-start;
        FrameStalls.upload(ns, bytes, 1);
        plainBytes+=bytes;plainNs+=ns;
        frameUploads+=ns;
        uploadPeak=Math.max(uploadPeak,ns);
    }
    private static long uploadPeak, frameUploads, worstUploads;
    private static long lightNs, lightPeak;
    private static int lightQueue, lightYields, pacedFrames, guiFrames;
    private static final FrameTail tail=new FrameTail();
    private static long atlasNs,atlasFrame,atlasMax,worstAtlas;
    private static int skipped;
    private static final long[] pageNs=new long[StreamPages.COUNT];
    private static final int[] pageCalls=new int[StreamPages.COUNT];
    private static int parkedMask, avoided, avoidedFallback, pageProbes, pageRecoveries, isolatedSmall;
    private static Object world;

    static void page(QuadStream stream,boolean success){
        if(last==0)return;
        parkedMask=stream.parkedMask();
        if (stream.smallBatch()) {
            if (success && Integer.bitCount(parkedMask) >= 3) isolatedSmall++;
            return;
        }
        if (stream.probed()) {
            pageProbes++;
            if (success && (parkedMask & (1 << stream.page())) == 0) pageRecoveries++;
        }
        if(stream.avoided()){
            avoided++;
            if(!success)avoidedFallback++;
        }
        if(success){
            int i=stream.page();
            pageNs[i]+=stream.copyNs();
            pageCalls[i]++;
        }
    }

    private static long pageUs(int i){
        return pageCalls[i]==0?-1:pageNs[i]/pageCalls[i]/1000;
    }

    public static void atlas(long ns){
        if(last==0)return;
        atlasNs+=ns;
        atlasFrame+=ns;
    }
    public static void skippedInterpolation(){if(last!=0)skipped++;}
    private static double tenths(double value){return Math.round(value*10.0)/10.0;}

    public static void light(long ns,int size,boolean deferred){
        if(last==0)return;
        lightNs+=ns;
        lightPeak=Math.max(lightPeak,ns);
        lightQueue=Math.max(lightQueue,size);
        if(deferred)lightYields++;
    }
    private FrameCostLog(){}

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(OFF)return;
        if(e.phase==TickEvent.Phase.START)tickStart=System.nanoTime();
        else if(tickStart!=0){
            longestTick.accumulateAndGet(System.nanoTime()-tickStart,Math::max);
            tickStart=0;
        }
    }

    public static void blocks(boolean cached,long ns,int cells){
        if(last==0)return;
        blockNs+=ns;
        if(cached)hit+=cells;else miss+=cells;
    }

    public static long start(){return last==0?0:System.nanoTime();}
    public static void uploaded(long start,int bytes,boolean stream){
        if(start==0)return;
        long ns=System.nanoTime()-start;
        frameUploads+=ns;
        uploadPeak=Math.max(uploadPeak,ns);
        FrameStalls.upload(ns, bytes, stream ? 3 : 2);
        if(stream){
            if(bytes<(32<<10))smallDraws++;
            else if(bytes<(1<<20))mediumDraws++;
            streamDraws++;streamBytes+=bytes;streamNs+=ns;
            streamMax=Math.max(streamMax,bytes);
            if(bytes>(4<<20))expandedDraws++;
        }else{
            uploadBytes+=bytes;uploadNs+=ns;
            namedMax=Math.max(namedMax,bytes);
        }
    }
    public static void entities(long ns){if(last!=0)FrameStalls.entities(ns);}
    public static void largeStream(){if(last!=0)largeStreams++;}
    public static void busy(){if(last!=0)streamBusy++;}

    @SubscribeEvent public static void chunk(net.minecraftforge.event.level.ChunkEvent.Load event) {
        if (event.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel level) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.isSameThread() && level == mc.level) {
                if(last!=0)FrameStalls.arrived();
                GenerationPressure.chunkArrived();
                com.yourname.radaraddon.world.TerrainPacing.arrival();
            }
        }
    }

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        if(e.phase!=TickEvent.Phase.START)return;
        Minecraft mc=Minecraft.getInstance();
        FrozenBlockGpu.collect(mc.level==null);
        boolean playing=mc.level!=null && mc.player!=null && mc.isWindowActive() && !mc.isPaused();
        if(playing)ClientCapacity.update(System.nanoTime());
        GenerationPressure.frame(playing && mc.hasSingleplayerServer() && mc.screen == null, System.nanoTime(),
                com.yourname.radaraddon.world.SinglePlayerThreadTune::generationBusy);
        AtlasBudget.frame(playing);
        if(OFF)return;
        if(!playing){
            if(last!=0){finish(true);last=0;world=null;}
            return;
        }
        long now=System.nanoTime();
        if(world!=mc.level){finish(true);world=mc.level;last=now;return;}
        long delta=now-last;
        last=now;
        MeshCost.frame(delta, tickStart);
        tail.record(delta);
        elapsed+=delta;
        frames++;
        if(mc.screen!=null)guiFrames++;
        if(RenderPacing.stressed())pacedFrames++;
        if(delta>worst){worst=delta;worstUploads=frameUploads;worstAtlas=atlasFrame;}
        atlasMax=Math.max(atlasMax,atlasFrame);
        atlasFrame=0;
        frameUploads=0;
        if(delta>=50_000_000L)slow++;
        bins[(int)Math.min(1000,delta/1_000_000)]++;
        if(elapsed>=10_000_000_000L)finish(false);
    }

    private static void finish(boolean discontinuity){
        if(frames>0)report();
        if(!discontinuity) AllocationWindow.request();
        FrameStalls.finish(discontinuity);
        MeshCost.finish(frames);
        tail.reset(discontinuity);
        reset();
    }

    private static void report(){
        int p95=0,sum=0;
        while(p95<1000 && (sum+=bins[p95])*100L<95L*frames)p95++;
        long tick=longestTick.getAndSet(0);
        RadarAddonMod.LOGGER.info("[FrameCost] frames={} fps={} p95Ms={} worstMs={} over50={} integratedTickMaxMs={} blockUsPerFrame={} cachedCells={} originalCells={} namedKiB={} namedUs={} streamKiB={} streamUs={} streamDraws={} busy={} largeStreams={} lightUsPerFrame={} lightPeakUs={} lightQueueMax={} lightYields={} pacedFrames={} guiFrames={} namedMaxKiB={} streamMaxKiB={} over4MiB={} uploadPeakUs={} worstFrameUploadUs={} low1={} minSecond={} below70={} worstUs={} atlasUsPerFrame={} atlasPeakUs={} worstFrameAtlasUs={} skippedInterpolations={} pageUs={}/{}/{}/{} parkedMask={} avoided={} avoidedFallback={} pageMiB={} dynamicMask={} staticMask={} streamMask={} heapTight={} plainKiB={} plainUs={} eligibleKiB={} deferredHeapKiB={} excludedShaderOrGLKiB={} smallDraws={} mediumDraws={} hingeDraws={} hingeInstances={} hingeFaces={} staticPartBatches={} c2mePressureWindows={} pageProbes={} pageRecoveries={} isolatedSmall={} arrivalBursts={} mappedRecoveryDraws={} sortedDraws={} triangleDraws={} mixedKiB={} streamFences={}",
                frames,Math.round(frames*1e10/elapsed)/10.0,p95,worst/1_000_000,slow,tick/1_000_000,
                blockNs/frames/1000,hit,miss,uploadBytes/1024,uploadNs/1000,streamBytes/1024,streamNs/1000,streamDraws,streamBusy,largeStreams,
                lightNs/frames/1000,lightPeak/1000,lightQueue,lightYields,pacedFrames,guiFrames,
                namedMax/1024,streamMax/1024,expandedDraws,uploadPeak/1000,worstUploads/1000,
                tenths(tail.low()),tenths(tail.minimum()),tail.misses(),worst/1000,
                atlasNs/frames/1000,atlasMax/1000,worstAtlas/1000,skipped,
                pageUs(0),pageUs(1),pageUs(2),pageUs(3),parkedMask,avoided,avoidedFallback,
                LargeQuadDraw.PAGE>>20,DynamicVertexUpload.dynamicMask(),
                DynamicVertexUpload.staticMask(),LargeQuadDraw.selectedMask(),ClientCapacity.tight(),
                plainBytes/1024,plainNs/1000,eligibleBytes/1024,deferredBytes/1024,excludedBytes/1024,smallDraws,mediumDraws,jointCalls,jointCount,jointFaces,partBatches,GenerationPressure.drainContention(),pageProbes,pageRecoveries,isolatedSmall,GenerationPressure.drainBursts(),UploadBackoff.drainMapped(), sortedDraws, triangleDraws, mixedBytes/1024, LargeQuadDraw.drainFences());
    }

    private static void reset(){
        partBatches=sortedDraws=triangleDraws=0;
        mixedBytes=0;
        Arrays.fill(pageNs,0);
        Arrays.fill(pageCalls,0);
        parkedMask=avoided=avoidedFallback=pageProbes=pageRecoveries=isolatedSmall=0;
        atlasNs=atlasFrame=atlasMax=worstAtlas=0;
        skipped=0;
        plainBytes=plainNs=eligibleBytes=deferredBytes=excludedBytes=0;
        jointCalls=jointCount=mediumDraws=smallDraws=0;
        jointFaces=0;
        namedMax=streamMax=expandedDraws=0;
        uploadPeak=frameUploads=worstUploads=0;
        lightNs=lightPeak=0;
        lightQueue=lightYields=pacedFrames=guiFrames=0;
        Arrays.fill(bins,0);
        longestTick.set(0);
        frames=slow=hit=miss=streamDraws=streamBusy=largeStreams=0;
        elapsed=worst=blockNs=uploadNs=uploadBytes=streamBytes=streamNs=0;
    }
}
