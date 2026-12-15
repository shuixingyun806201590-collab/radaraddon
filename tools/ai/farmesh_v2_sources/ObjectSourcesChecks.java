package com.yourname.radaraddon.dhground;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBiomeWrapper;
import com.seibel.distanthorizons.api.interfaces.block.IDhApiBlockStateWrapper;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataCache;
import com.seibel.distanthorizons.api.interfaces.data.IDhApiTerrainDataRepo;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiWorldProxy;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.data.DhApiTerrainDataPoint;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Actual official API types and real MC block/biome values; service responses below are explicit fixtures. */
public final class ObjectSourcesChecks {
    private static int assertions;
    private static void check(boolean b, String why) { assertions++; if (!b) throw new AssertionError(why); }
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--dh-only")) {
            SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
            for (var b : List.of(Blocks.STONE, Blocks.GRASS_BLOCK, Blocks.AIR, Blocks.RED_TERRACOTTA))
                for (var state : b.getStateDefinition().getPossibleStates()) state.initCache();
            watchdog(); dhApi();
            System.out.println("PASS DH API height, world identity, materials, light and batch cache: " + assertions);
            return;
        }
        queue(); defer(); watchdog(); permits();
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        dhApi(); savedWorldScan(); assertions += ObjectEditChecks.run();
        System.out.println("FARMESH_V2_SOURCES_PASS assertions=" + assertions + " cases=global-cap/lease/promotion/backpressure/cancel/watchdog/DH-real-api/complete-columns/world-identity/negative-Y/material/light/biome");
    }
    private static void defer() {
        Backend b = new Backend();
        b.busy = true;
        var q = new DhGroundObjectPrepareQueue<Object>(b);
        var w = new Object();
        q.offer(w, 5, 6, 2, 1, null);
        q.tick(1, 2, 35);
        b.future.get(1L).complete(false);
        q.tick(2, 2, 35);
        check(q.deferred == 1 && q.activeCount() == 0 && q.pendingCount() == 1 && b.failures == 0, "yield pending");
        q.tick(6, 2, 35);
        check(b.acquired.size() == 1, "no early retry");
        b.mspt = 40;
        q.tick(7, 2, 35);
        check(b.acquired.size() == 1, "retry respects current MSPT");
        b.mspt = 12;
        q.tick(8, 2, 35);
        check(b.acquired.size() == 2 && b.released.equals(List.of(1L)), "fresh private request");
        b.future.get(2L).complete(false);
        q.tick(9, 2, 35);
        check(q.pendingCount() == 0 && q.activeCount() == 0 && q.deferred == 2 && q.failed == 0
                && !q.offer(w, 5, 6, 0, 10, null) && b.released.equals(List.of(1L, 2L)), "bounded pressure");
        b.busy = false;
        q.offer(w, 5, 7, 2, 11, null);
        q.tick(11, 2, 35);
        b.future.get(3L).complete(false);
        q.tick(12, 2, 35);
        check(q.failed == 1 && b.failures == 1, "normal failures still visible");
        q.offer(w, 7, 7, 1, 13, null);
        q.tick(13, 2, 35, 1, true);
        check(q.pendingCount() == 1 && q.activeCount() == 0, "visual yield");
        q.offer(w, 8, 8, 8, 14, UUID.randomUUID());
        q.tick(14, 2, 35, 1, true);
        check(q.activeCount() == 1 && b.actual.get(4L), "construction progresses during yield");
        b.future.get(4L).complete(true);
        q.tick(15, 2, 35, 1, true);
        check(q.inFlightCount() == 0 && q.pendingCount() == 1, "finish work during yield");
        q.tick(16, 2, 35, 1, false);
        check(q.pendingCount() == 0 && q.inFlightCount() == 1, "resume visual work");
        q.clear();
        check(b.released.size() == 5, "no leaked tickets");
    }

    private static void queue() {
        Backend b = new Backend(); DhGroundObjectPrepareQueue<Object> q = new DhGroundObjectPrepareQueue<>(b);
        Object a = new Object(), c = new Object(); UUID city = UUID.randomUUID();
        q.offer(a, 0, 0, 1, 0, null); q.offer(c, 0, 0, 2, 0, null); q.offer(a, 1, 0, 3, 0, null);
        q.tick(1, 2, 35); check(q.activeCount() == 1 && b.acquired.size() == 1, "one start per tick");
        q.tick(2, 2, 35); q.tick(3, 2, 35);
        check(q.activeCount() == 2 && b.acquired.size() == 2 && q.pendingCount() == 1, "global cap across dimensions");
        q.offer(a, 0, 0, 1, 3, null); check(q.activeCount() == 2, "same chunk deduplicated");
        long first = b.acquired.get(0); b.future.get(first).complete(true); q.tick(4, 2, 35);
        check(q.activeCount() == 3 && q.inFlightCount() == 2 && !b.released.contains(first), "data-ready future keeps ticket until capture");
        b.captured.add(new DhGroundObjectPrepareKey<>(a, 0, 0)); b.mspt = 48; q.tick(5, 2, 35);
        check(b.released.contains(first) && q.activeCount() == 2, "MSPT halts new work but releases completed tickets");
        b.wanted = false; q.tick(6, 2, 35);
        check(q.activeCount() == 0 && q.pendingCount() == 0 && b.released.size() == 3, "subscription removal cancels all tickets under load");
        b.wanted = true; b.mspt = 0; b.captured.clear();
        q.offer(a, 8, 8, 2, 10, null); q.tick(10, 2, 35); long dh = b.acquired.get(b.acquired.size()-1);
        check(!b.actual.get(dh), "ordinary missing data may check DH first");
        q.offer(a, 8, 8, 2, 11, city);
        check(b.released.contains(dh) && b.future.get(dh).isCancelled() && q.activeCount() == 0, "city promotes DH-only request without orphaning it");
        q.tick(11, 2, 35); long real = b.acquired.get(b.acquired.size()-1);
        check(b.actual.get(real) && !q.holdsReady(a, 8, 8, city, 11), "city has real-world lease but cannot read before FULL");
        b.future.get(real).complete(true); q.tick(12, 2, 35);
        check(q.holdsReady(a, 8, 8, city, 12), "FULL owner becomes ready");
        b.captured.add(new DhGroundObjectPrepareKey<>(a, 8, 8)); q.tick(30, 2, 35);
        check(!b.released.contains(real), "city hold survives complete object capture");
        q.offer(a, 8, 8, 2, 30, city); q.tick(60, 2, 35);
        check(!b.released.contains(real), "owner renewal extends lease");
        q.releaseOwner(a, 8, 8, city); q.tick(61, 2, 35);
        check(b.released.contains(real), "explicit city release unpins captured chunk");
        q.offer(c, 3, 0, 2, 70, null); q.tick(70, 2, 35); long timeout = b.acquired.get(b.acquired.size()-1);
        q.tick(1271, 2, 35); check(b.released.contains(timeout) && q.timedOut == 1, "never-completing generation has finite ticket age");
        check(!q.offer(c, 3, 0, 2, 1272, city), "timeout retry is cooled down");
        q.offer(c, 4, 0, 2, 1300, city); q.tick(1300, 2, 35); long lease = b.acquired.get(b.acquired.size()-1);
        b.future.get(lease).complete(true); b.captured.add(new DhGroundObjectPrepareKey<>(c, 4, 0)); q.tick(1341, 2, 35);
        check(b.released.contains(lease), "abandoned city owner expires after 40 ticks");
        q.offer(c, 5, 0, 2, 1400, null); q.tick(1400, 2, 35); long fail = b.acquired.get(b.acquired.size()-1);
        b.future.get(fail).completeExceptionally(new IllegalStateException("test")); q.tick(1401, 2, 35);
        check(b.released.contains(fail) && b.failures == 1, "failed future releases its private ticket once");
        for (int i = 0; i < 1000; i++) q.offer(a, i, 9, i, 1500, null);
        check(q.pendingCount() <= 256, "bounded discovery backlog");
        q.tick(1500, 2, 35); q.closeWorld(a);
        check(q.activeCount() == 0 && q.pendingCount() == 0, "world close removes all pending and active work");
        check(b.released.size() == new HashSet<>(b.released).size(), "every acquired ticket released at most once");
        Backend one = new Backend(); DhGroundObjectPrepareQueue<Object> pair = new DhGroundObjectPrepareQueue<>(one);
        pair.offer(a, 1, 1, 1, 1, city); pair.offer(a, 2, 1, 2, 1, city); pair.tick(1, 1, 35);
        check(pair.inFlightCount() == 1 && pair.activeCount() == 1, "one-slot server starts one rail endpoint");
        one.future.get(one.acquired.get(0)).complete(true); pair.tick(2, 1, 35);
        check(pair.inFlightCount() == 1 && pair.activeCount() == 2, "ready first endpoint retains lease while second uses single generation slot");
        one.future.get(one.acquired.get(1)).complete(true); pair.tick(3, 1, 35);
        check(pair.holdsReady(a, 1, 1, city, 3) && pair.holdsReady(a, 2, 1, city, 3) && pair.inFlightCount() == 0,
                "both rail endpoints ready together without exceeding one generation future");
        one.mspt = 48; pair.offer(a, 3, 1, 3, 4, city); pair.tick(4, 1, 35);
        check(pair.pendingCount() == 1 && pair.pressureTicks == 1, "MSPT backpressure includes city requests");
        pair.clear(); check(one.released.size() == 2 && pair.activeCount() == 0, "shutdown releases ready held endpoints");
        pair.offer(a, 7, 7, 1, 10, city); pair.releaseOwner(a, 7, 7, city);
        check(pair.pendingCount() == 0, "abandoned owner-only pending request is deleted immediately");
        pair.offer(a, 8, 7, 1, 10, null); pair.offer(a, 8, 7, 1, 10, city); pair.releaseOwner(a, 8, 7, city);
        check(pair.pendingCount() == 1, "city release cannot remove independently requested object data");
        pair.clear();
        pair.offer(a, 9, 7, 1, 10, city); pair.tick(51, 1, 35);
        check(pair.pendingCount() == 0 && pair.activeCount() == 0, "expired owner-only queue never starts generation");
    }
    private static final class Backend implements DhGroundObjectPrepareBackend<Object> {
        boolean wanted = true, busy; double mspt; int failures;
        public boolean deferred(long ticket) { return busy; }
        final Set<DhGroundObjectPrepareKey<Object>> captured = new HashSet<>();
        final List<Long> acquired = new ArrayList<>(), released = new ArrayList<>();
        final Map<Long, CompletableFuture<Boolean>> future = new HashMap<>();
        final Map<Long, Boolean> actual = new HashMap<>();
        public boolean wanted(Object w,int x,int z){return wanted;}
        public boolean captured(Object w,int x,int z){return captured.contains(new DhGroundObjectPrepareKey<>(w,x,z));}
        public double millisPerTick(Object w){return mspt;}
        public CompletableFuture<Boolean> acquire(Object w,int x,int z,long ticket,boolean real){
            acquired.add(ticket); actual.put(ticket,real); CompletableFuture<Boolean> f=new CompletableFuture<>();future.put(ticket,f);return f;}
        public void ready(Object w,int x,int z,long tick){}
        public void release(Object w,int x,int z,long ticket){released.add(ticket);}
        public void failure(Object w,int x,int z,Throwable t){failures++;}
    }
    private static void watchdog() throws Exception {
        DhGroundObjectReadGate gate = new DhGroundObjectReadGate("farmesh-test-foreign-api");
        CountDownLatch entered = new CountDownLatch(1), exited = new CountDownLatch(1);
        AtomicBoolean free = new AtomicBoolean(); AtomicInteger calls = new AtomicInteger();
        DhGroundObjectReadTask<Integer> stuck = gate.start(() -> {
            entered.countDown(); calls.incrementAndGet();
            while (!free.get()) { try { Thread.sleep(2); } catch (InterruptedException ignored) {} }
            exited.countDown(); return 9;
        });
        check(entered.await(2,TimeUnit.SECONDS), "foreign read started on background worker");
        stuck.cancel(); check(stuck.result.isCancelled() && gate.physicallyBusy(), "cancelled Future is not mistaken for stopped worker");
        for(int i=0;i<100;i++) check(gate.start(() -> 3) == null, "quarantined worker cannot multiply threads");
        check(calls.get()==1, "only one physical foreign call");
        free.set(true); check(exited.await(2,TimeUnit.SECONDS), "foreign fixture exits");
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
        while(gate.physicallyBusy() && System.nanoTime()<deadline)Thread.yield();
        DhGroundObjectReadTask<Integer> next=gate.start(() -> 17);
        check(next!=null && next.result.get(2,TimeUnit.SECONDS)==17, "same bounded gate recovers only after physical exit");
        check(stuck.result.isCancelled(), "late old result cannot resurrect cancelled data");
        check(!next.expired(next.started+10_000_000_000L,2_000_000_000L),"delayed consumer does not expire delivered data");
        check(next.expired(next.started+10_000_000_000L,0),"actual worker duration still subject to deadline");
        var waiting=new DhGroundObjectReadTask<Integer>();
        check(waiting.expired(waiting.started+3_000_000_000L,2_000_000_000L),"unfinished read expires on time");
    }
    private static void permits() {
        DhGroundObjectGenerationGate gate = new DhGroundObjectGenerationGate();
        DhGroundObjectGenerationPermit a = gate.acquire(1);
        check(a != null && gate.acquire(1) == null, "physical vanilla requests respect global configured cap");
        CompletableFuture<Boolean> shared = new CompletableFuture<>();
        CompletableFuture<Boolean> privateSubscriber = shared.thenApply(v -> v);
        shared.whenComplete((v, failure) -> a.release());
        privateSubscriber.cancel(false);
        check(gate.count() == 1 && gate.acquire(1) == null, "cancelled subscriber retains physical permit until actual MC completion");
        shared.complete(true); check(gate.count() == 0, "real completion releases physical permit");
        DhGroundObjectGenerationPermit old = gate.acquire(1); gate.stopped();
        DhGroundObjectGenerationPermit fresh = gate.acquire(1); old.release();
        check(gate.count() == 1, "late result from stopped server cannot release new server's permit");
        fresh.release(); fresh.release(); check(gate.count() == 0, "physical permit release is idempotent");
    }
    private static void savedWorldScan() throws Exception {
        Path dir = Files.createTempDirectory(Path.of("."), "saved-world-probe-");
        ChunkPos saved = new ChunkPos(-39, 21), absent = new ChunkPos(17, -16), legacy = new ChunkPos(0, 0);
        CompoundTag currentTag = new CompoundTag(); currentTag.putString("Status", "minecraft:full"); currentTag.putInt("DataVersion", 3465);
        CompoundTag oldTag = new CompoundTag(), oldBody = new CompoundTag(); oldBody.putString("Status", "full"); oldTag.put("Level", oldBody);
        try (ChunkStorage storage = new ChunkStorage(dir, DataFixers.getDataFixer(), false)) {
            storage.write(saved, currentTag); storage.write(legacy, oldTag); storage.flushWorker();
        }
        DhGroundObjectGenerationGate gate = new DhGroundObjectGenerationGate();
        try (ChunkStorage storage = new ChunkStorage(dir, DataFixers.getDataFixer(), false)) {
            check(DhGroundObjectSavedChunkProbe.exists(storage.chunkScanner(), saved, gate.acquire(2)).get(5, TimeUnit.SECONDS),
                    "actual vanilla region scanner detects saved chunk without generating/loading it");
            check(!DhGroundObjectSavedChunkProbe.exists(storage.chunkScanner(), absent, gate.acquire(2)).get(5, TimeUnit.SECONDS),
                    "actual vanilla region scanner distinguishes never-saved chunk");
            check(DhGroundObjectSavedChunkProbe.exists(storage.chunkScanner(), legacy, gate.acquire(2)).get(5, TimeUnit.SECONDS),
                    "legacy saved chunk header also takes priority over DH cache");
            check(gate.count() == 0, "physical IO permits released by actual scanner completion");
        }
    }
    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},handler);
    }
    private static IDhApiBlockStateWrapper block(BlockState state) {
        return proxy(IDhApiBlockStateWrapper.class,(o,m,a)->{if(m.getName().equals("getWrappedMcObject"))return state;throw new AssertionError(m);});
    }
    private static IDhApiLevelWrapper level(Object identity) { return level(identity,64); }
    private static IDhApiLevelWrapper level(Object identity, int height) {
        return proxy(IDhApiLevelWrapper.class,(o,m,a)->switch(m.getName()) {
            case "getWrappedMcObject"->identity; case "getMinHeight"->-64;case "getMaxHeight"->height;case "hasSkyLight"->true;
            default->throw new AssertionError("Unexpected/writing DH level API: "+m);});
    }
    private static int at(DhGroundObjectChunk c,int x,int z,int y) {
        for(int i=c.offset(x*16+z);i<c.end(x*16+z);i++)if(c.bottom(i)<=y && y<c.top(i))return i;return -1;
    }
    private static void dhApi() throws Exception {
        Object actual = new Object(), alien = new Object(), server = new Object();
        IDhApiLevelWrapper actualWrapper=level(actual), alienWrapper=level(alien), serverWrapper=level(server);
        List<IDhApiLevelWrapper> worlds=new ArrayList<>(List.of(alienWrapper,actualWrapper,serverWrapper));
        DhApi.Delayed.worldProxy=proxy(IDhApiWorldProxy.class,(o,m,a)->{
            if(m.getName().equals("getAllLoadedLevelWrappers"))return worlds;throw new AssertionError("DH mutation/unsupported world access: "+m);});
        Biome biome = new Biome.BiomeBuilder().hasPrecipitation(true).temperature(.8f).downfall(.4f)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0x123abc).waterFogColor(0).skyColor(0)
                        .grassColorOverride(0x247a39).foliageColorOverride(0x357b2a).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
        Biome[] suppliedBiome = {biome};
        IDhApiBiomeWrapper bw=proxy(IDhApiBiomeWrapper.class,(o,m,a)->{
            if(m.getName().equals("getWrappedMcObject"))return Holder.direct(suppliedBiome[0]);throw new AssertionError(m);});
        IDhApiBlockStateWrapper air=proxy(IDhApiBlockStateWrapper.class,(o,m,a)->switch(m.getName()){
            case "getWrappedMcObject" -> null; // Forge DH AIR sentinel
            case "isAir" -> true;
            default -> throw new AssertionError(m);
        });
        IDhApiBlockStateWrapper stone=block(Blocks.STONE.defaultBlockState()),
                grass=block(Blocks.GRASS_BLOCK.defaultBlockState()), roof=block(Blocks.RED_TERRACOTTA.defaultBlockState());
        DhApiTerrainDataPoint[][][] data=new DhApiTerrainDataPoint[16][16][];
        for(int x=0;x<16;x++)for(int z=0;z<16;z++)data[x][z]=new DhApiTerrainDataPoint[]{
            DhApiTerrainDataPoint.create((byte)0,0,15,16,64,air,bw),
            DhApiTerrainDataPoint.create((byte)0,0,0,15,16,roof,bw),
            DhApiTerrainDataPoint.create((byte)0,7,3,0,15,air,bw),
            DhApiTerrainDataPoint.create((byte)0,0,0,-1,0,grass,bw),
            DhApiTerrainDataPoint.create((byte)0,0,0,-64,-1,stone,bw)};
        AtomicInteger closed=new AtomicInteger(), reads=new AtomicInteger();
        DhApi.Delayed.terrainRepo=proxy(IDhApiTerrainDataRepo.class,(o,m,a)->switch(m.getName()) {
            case "createSoftCache"->proxy(IDhApiTerrainDataCache.class,(co,cm,ca)->{if(cm.getName().equals("clear") || cm.getName().equals("close")){closed.incrementAndGet();return null;}throw new AssertionError(cm);});
            case "getAllTerrainDataAtChunkPos"->{reads.incrementAndGet();check(a[0]==worlds.stream().filter(w->w.getWrappedMcObject()==actual).findFirst().orElseThrow(),"uses exact validated DH world handle");yield DhApiResult.createSuccess(data);}
            default->throw new AssertionError("DH mutation/unsupported repo method: "+m);});
        DhGroundObjectDhAccess api=DhGroundObjectDhAccess.optional();check(api!=null,"official jar public API resolves");
        worlds.set(1,level(actual,384));
        check(api.select(actual,null,-64,320)!=null,"Forge DH reports 384 blocks instead of top Y");
        check(api.select(actual,null,-64,319)==null,"reject incompatible world heights");
        worlds.set(1,level(actual,320));
        check(api.select(actual,null,-64,320)!=null,"support absolute upper bound");
        worlds.set(1,level(actual,128));
        var batch=api.readBatch(api.select(actual,null,-64,64),List.of(
                DhGroundObjectChunk.key(-19,11),DhGroundObjectChunk.key(-18,11)),73);
        check(batch.size()==2 && batch.get(0).minY==-64 && batch.get(0).maxY==64
                && reads.get()==2 && closed.get()==1,"one cleared cache per two reads with relative world height");
        reads.set(0); closed.set(0);
        var boundary=api.readBatch(api.select(actual,null,-64,64),List.of(
                DhGroundObjectChunk.key(-1,-1),DhGroundObjectChunk.key(0,-1),DhGroundObjectChunk.key(0,0)),74);
        check(boundary.size()==3 && closed.get()==3,"negative page boundaries own independent caches");
        reads.set(0); closed.set(0);
        worlds.set(1,actualWrapper);
        DhGroundObjectDhContext ctx=api.select(actual,null,-64,64);
        check(ctx!=null && ctx.wrapper()==actualWrapper,"world identity beats first matching dimension");
        check(api.select(new Object(),null,-64,64)==null,"another connection cannot reuse dimension-name cache");
        check(api.select(actual,null,0,64)==null,"height mismatch rejects stale context");
        worlds.removeIf(w -> w == actualWrapper);
        check(api.select(actual,server,-64,64).wrapper()==serverWrapper,"explicit current integrated-server fallback accepted");
        worlds.add(actualWrapper);
        DhGroundObjectChunk result=api.read(ctx,-19,11,73);
        check(result!=null && result.revision==73 && result.chunkX==-19,"complete real-API fixture imports");
        check(result.bottom(at(result,0,0,-63))==-64,"negative Y remains absolute, no double minY offset");
        check(at(result,0,0,8)<0,"air gap below roof is preserved");
        int floor=at(result,0,0,-1), roofSpan=at(result,0,0,15);
        check(result.color(floor)==0x247a39,"Holder<Biome> unwrap preserves override tint");
        check(result.material(roofSpan).equals("minecraft:red_terracotta"),"actual material identity survives DH API");
        check(result.light(floor,DhGroundObjectChunk.UP)==0x37,"neighbor air sky and block light survives");
        check(result.light(roofSpan,DhGroundObjectChunk.UP)==0xf0,"roof receives real above-air sky light");
        suppliedBiome[0] = new Biome.BiomeBuilder().hasPrecipitation(true).temperature(.8f).downfall(.4f)
                .specialEffects(new BiomeSpecialEffects.Builder().fogColor(0).waterColor(0x123abc).waterFogColor(0).skyColor(0).build())
                .mobSpawnSettings(MobSpawnSettings.EMPTY).generationSettings(BiomeGenerationSettings.EMPTY).build();
        DhGroundObjectChunk climate = api.read(ctx, -19, 11, 74);
        int climateFloor = at(climate, 0, 0, -1);
        check(climate.tintKind(climateFloor) == DhGroundObjectMaterial.CLIMATE_GRASS
                        && climate.color(climateFloor) == DhGroundObjectBiomeTint.capture(suppliedBiome[0], -302, 178).grass(),
                "DH ordinary biome retains exact client-colormap descriptor without initialized server color tables");
        check(DhGroundObjectCodec.decode(DhGroundObjectCodec.encode(climate)).sameContent(climate),
                "DH climate descriptors survive the shared network and disk body");
        suppliedBiome[0] = biome;
        DhApiTerrainDataPoint[] saved=data[4][5]; data[4][5]=new DhApiTerrainDataPoint[0];
        check(api.read(ctx,0,0,0)==null,"successful DH empty/missing column cannot erase terrain");
        data[4][5]=null;check(api.read(ctx,0,0,0)==null,"null column rejected");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,0,64,air,bw)};
        check(api.read(ctx,0,0,0)==null,"unknown missing lower world rejected");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,-64,65,air,bw)};
        check(api.read(ctx,0,0,0)!=null,"one over-height sky run clipped");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,-64,66,air,bw)};
        check(api.read(ctx,0,0,0)==null,"two extra cells rejected");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,-64,65,stone,bw)};
        check(api.read(ctx,0,0,0)==null,"solid overflow rejected");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,64,65,air,bw)};
        check(api.read(ctx,0,0,0)==null,"ceiling sentinel alone cannot establish coverage");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,64,65,air,bw),
                DhApiTerrainDataPoint.create((byte)0,0,0,-64,64,stone,bw)};
        check(api.read(ctx,0,0,0)!=null,"ceiling air above complete build height");
        data[4][5]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,0,65,air,bw),
                DhApiTerrainDataPoint.create((byte)0,0,0,-64,-1,stone,bw)};
        check(api.read(ctx,0,0,0)==null,"extra sky never repairs a hole");
        data[4][5]=saved;
        for(int x=0;x<16;x++)for(int z=0;z<16;z++)data[x][z]=new DhApiTerrainDataPoint[]{DhApiTerrainDataPoint.create((byte)0,0,15,-64,64,air,bw)};
        check(api.read(ctx,0,0,0).size()==0,"complete known-air chunk is valid empty coverage");
        check(closed.get()==reads.get(),"DH cache closes on both import and partial-data rejection");
    }
}
