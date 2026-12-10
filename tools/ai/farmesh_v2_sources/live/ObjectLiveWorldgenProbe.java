package com.yourname.radaraddon.dhground;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.Ticket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;

/** Actual DedicatedServer world, production producer/store; only subscription + Forge/VS integration are fixtures. */
public final class ObjectLiveWorldgenProbe {
    private static final int X = 128, Z = -128;
    private static final UUID CITY = new UUID(17, 19);
    private static DhGroundObjectPrepareMinecraft backend;
    private static DhGroundObjectPrepareQueue<DhGroundObjectWorld> queue;
    private static DhGroundObjectWorld world;
    private static long tick, begin, maxTickNanos, maxProducerNanos;
    private static int phase, lightWait, readyAt, editY, editAt, immediateLight, immediateSnapshotLight;
    private static boolean repeatedEdit;
    private static long editRevision;
    private static boolean done;
    public static volatile boolean wanted = true;

    public static void tick(MinecraftServer server) {
        if (done) return;
        try {
            if (server.overworld() == null) return;
            tick++;
            if (world == null) {
                if (tick < 20) return;
                ServerLevel level = server.overworld();
                if (level.getChunkSource().getChunkNow(X,Z) != null) throw new AssertionError("probe target already loaded");
                begin = System.nanoTime();
                backend = new DhGroundObjectPrepareMinecraft(); queue = new DhGroundObjectPrepareQueue<>(backend);
                Path cache = server.getWorldPath(LevelResource.ROOT).resolve("far-object-probe-cache");
                world = new DhGroundObjectWorld(level,new DhGroundObjectStore(cache,2,99,System.out::println),99,tick);
                world.store.request(X,Z,tick);
                System.out.println("LIVE_PROBE_STARTED chunk="+X+","+Z+" loaded=false generator="+level.getChunkSource().getGenerator().getClass().getSimpleName());
            }
            long started = System.nanoTime();
            if (phase == 0) {
                queue.offer(world,X,Z,0,tick,(Boolean.getBoolean("farmesh.existingDisk")||Boolean.getBoolean("farmesh.automatic"))?null:CITY);
                backend.tick(tick); queue.tick(tick,1,35);
                world.store.tick(world.level,tick,System.nanoTime()+2_000_000L);
                maxProducerNanos=Math.max(maxProducerNanos,System.nanoTime()-started);
                LevelChunk chunk = world.level.getChunkSource().getChunkNow(X,Z);
                if (chunk != null && !chunk.isLightCorrect()) lightWait++;
                if (Boolean.getBoolean("farmesh.dumpOnly") && chunk != null && chunk.isLightCorrect()) {
                    DhGroundObjectSnapshot snapshot=DhGroundObjectCapture.copy(world.level,X,Z,System.nanoTime()+20_000_000L);
                    if(snapshot!=null){
                        ObjectSnapshotDump.write(snapshot,Path.of("detached-snapshot.fsn.gz"));
                        System.out.println("LIVE_DUMP_READY "+Path.of("detached-snapshot.fsn.gz").toAbsolutePath());
                        Files.writeString(Path.of("live-worldgen-result.txt"),"LIVE_WORLDGEN_PASS detached-dump-only; not pipeline acceptance\n");
                        done=true;queue.clear();world.store.close();server.halt(false);return;
                    }
                }
                if (world.store.buildRejected >= 2 && !Boolean.getBoolean("farmesh.dumpOnly"))
                    throw new AssertionError("real generated chunk repeatedly exceeds capture bound");
                if ((Boolean.getBoolean("farmesh.existingDisk") || Boolean.getBoolean("farmesh.automatic") || queue.holdsReady(world,X,Z,CITY,tick)) && world.store.current(X,Z)) {
                    if (chunk == null || chunk.getStatus() != ChunkStatus.FULL || !chunk.isLightCorrect()) throw new AssertionError("ready chunk incomplete");
                    if (world.level.getChunkSource().isPositionTicking(ChunkPos.asLong(X,Z))) throw new AssertionError("FarMesh enabled block/entity ticking");
                    DhGroundObjectChunk captured = world.store.get(X,Z);
                    if (captured == null || captured.size() == 0) throw new AssertionError("real generated terrain was not captured");
                    byte[] wire=DhGroundObjectCodec.encode(captured);
                    if(!DhGroundObjectCodec.decode(wire).sameContent(captured) || wire.length!=DhGroundObjectCodec.encodedSize(captured))
                        throw new AssertionError("real world material/light network round-trip failed");
                    if(Boolean.getBoolean("farmesh.existingDisk") && (backend.diskHits<1 || backend.dhHits!=0 || backend.dhMisses!=0))
                        throw new AssertionError("existing real disk did not bypass DH/new-only source selection");
                    int trees=0; for(int s=0;s<captured.size();s++)if(captured.kind(s)==DhGroundObjectChunk.LOG||captured.kind(s)==DhGroundObjectChunk.LEAVES)trees++;
                    System.out.println("LIVE_FULL_CAPTURED spans="+captured.size()+" materials="+captured.materialCount()+" treeRuns="+trees
                            +" bytes="+wire.length+" lightCorrect="+chunk.isLightCorrect()+" ticking=false copyAttempts="+world.store.copyAttempts+" copyReject="+world.store.copyRejected
                            +" lastCopyMs="+world.store.lastCopyNanos/1e6+" maxCopyMs="+world.store.maxCopyNanos/1e6+backend.status());
                    if(Boolean.getBoolean("farmesh.editCheck")) phase=4;
                    else { queue.releaseOwner(world,X,Z,CITY); phase=1; }
                    readyAt=(int)tick;
                }
            } else if (phase == 4) {
                queue.offer(world,X,Z,0,tick,CITY);backend.tick(tick);queue.tick(tick,1,35);
                world.store.tick(world.level,tick,System.nanoTime()+2_000_000L);
                // Exercise a city holding FULL past the old 200-tick capture timeout before its final edit.
                if(tick-readyAt>=220 && queue.holdsReady(world,X,Z,CITY,tick) && world.store.current(X,Z)) {
                    LevelChunk chunk=world.level.getChunkSource().getChunkNow(X,Z);int highest=world.level.getMinBuildHeight();
                    for(int x=0;x<16;x++)for(int z=0;z<16;z++)highest=Math.max(highest,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x,z));
                    editY=Math.min(world.level.getMaxBuildHeight()-4,highest+6);editAt=(int)tick;editRevision=world.store.get(X,Z).revision;
                    world.level.setBlock(new BlockPos(X*16+8,editY,Z*16+8),Blocks.GLOWSTONE.defaultBlockState(),3);
                    world.level.setBlock(new BlockPos(X*16+9,editY,Z*16+8),Blocks.AIR.defaultBlockState(),3);
                    world.level.setBlock(new BlockPos(X*16+10,editY,Z*16+8),Blocks.STONE.defaultBlockState(),3);
                    immediateLight=world.level.getBrightness(LightLayer.BLOCK,new BlockPos(X*16+9,editY,Z*16+8));
                    DhGroundObjectSnapshot immediate=DhGroundObjectCapture.copy(world.level,X,Z,System.nanoTime()+20_000_000L);
                    immediateSnapshotLight=immediate==null?-1:(immediate.light(9,editY,8)&15);
                    world.store.changed(X,Z,tick);world.store.tick(world.level,tick,System.nanoTime()+2_000_000L);
                    if(world.store.current(X,Z))throw new AssertionError("same-tick edit incorrectly considered light-current");
                    queue.releaseOwner(world,X,Z,CITY);
                    phase=5;
                    System.out.println("LIVE_EDIT_QUEUED lightCorrect="+chunk.isLightCorrect()+" engineBlockLight="+immediateLight+" sameTickSnapshotLight="+immediateSnapshotLight
                            +" heldTicks="+(tick-readyAt)+" ownerReleased=true privateTickets="+ownTickets(world.level));
                }
            } else if (phase == 5) {
                backend.tick(tick);queue.tick(tick,1,35);
                world.store.tick(world.level,tick,System.nanoTime()+2_000_000L);
                if(tick-editAt<20 && world.store.current(X,Z))throw new AssertionError("edit verification lease ended before confirmation sample");
                if(!world.store.current(X,Z) && (queue.activeCount()!=1 || ownTickets(world.level)!=1))
                    throw new AssertionError("ready ticket released while last city edit was still awaiting light confirmation");
                if(!repeatedEdit && tick-editAt>=2 && detachedJob()!=null) {
                    world.level.setBlock(new BlockPos(X*16+8,editY,Z*16+8),Blocks.SEA_LANTERN.defaultBlockState(),3);
                    world.store.changed(X,Z,tick);editAt=(int)tick;repeatedEdit=true;
                    System.out.println("LIVE_REPEAT_EDIT detachedJobActive=true newMaterial=minecraft:sea_lantern current="+world.store.current(X,Z));
                }
                if(world.store.current(X,Z)) {
                    DhGroundObjectChunk c=world.store.get(X,Z);int span=-1;
                    for(int i=c.offset(10*16+8);i<c.end(10*16+8);i++)if(c.bottom(i)<=editY&&editY<c.top(i)){span=i;break;}
                    int actual=world.level.getBrightness(LightLayer.BLOCK,new BlockPos(X*16+9,editY,Z*16+8));
                    int lamp=-1;for(int i=c.offset(8*16+8);i<c.end(8*16+8);i++)if(c.bottom(i)<=editY&&editY<c.top(i)){lamp=i;break;}
                    if(span<0 || actual<14 || (c.light(span,DhGroundObjectChunk.WEST)&15)!=actual || c.revision<=editRevision
                            || !repeatedEdit || lamp<0 || !c.material(lamp).equals("minecraft:sea_lantern"))
                        throw new AssertionError("incremental lamp lighting not reflected: actual="+actual+" encoded="+(span<0?-1:c.light(span,DhGroundObjectChunk.WEST)));
                    System.out.println("LIVE_EDIT_LIGHT_PASS delayTicks="+(tick-editAt)+" initial="+immediateLight+" snapshotInitial="+immediateSnapshotLight
                            +" final="+actual+" encoded="+(c.light(span,DhGroundObjectChunk.WEST)&15)+" current=true repeatedMaterial="+c.material(lamp)
                            +" privateTickets="+ownTickets(world.level));
                    queue.releaseOwner(world,X,Z,CITY);phase=1;readyAt=(int)tick;
                }
            } else if (phase == 1) {
                backend.tick(tick); queue.tick(tick,1,35);
                if (queue.activeCount()==0) {
                    if (ownTickets(world.level)!=0) throw new AssertionError("private ticket leaked after capture/release");
                    System.out.println("LIVE_RELEASED privateTickets=0 active=0 nonTicking=true");
                    // Start a second real request, then cancel while its vanilla future can still be pending.
                    queue.offer(world,X+128,Z,1,tick,CITY); queue.tick(tick,1,35); phase=2; readyAt=(int)tick;
                }
            } else if (phase == 2) {
                if (queue.activeCount()==0) {queue.offer(world,X+128,Z,1,tick,CITY);queue.tick(tick,1,35);readyAt=(int)tick;}
                else if (tick>readyAt) {
                    wanted=false; queue.closeWorld(world); world.store.close();
                    if (ownTickets(world.level)!=0) throw new AssertionError("private ticket leaked on cancellation");
                    phase=3; readyAt=(int)tick;
                    System.out.println("LIVE_CANCELLED privateTickets=0 active="+queue.activeCount()+backend.status());
                }
            } else if (phase == 3 && tick-readyAt>=10) {
                if(physicalRequests()!=0){
                    if(tick-readyAt>=200)throw new AssertionError("cancelled physical request still pending after 200 ticks: "+backend.status()
                            +" target="+world.level.getChunkSource().getChunkDebugData(new ChunkPos(X+128,Z)));
                    return;
                }
                String report="LIVE_WORLDGEN_PASS elapsedSeconds="+(System.nanoTime()-begin)/1e9+" maxProbeTickMs="+maxTickNanos/1e6+" maxProducerServiceMs="+maxProducerNanos/1e6
                        +" actualMinecraft=1.20.1 producer=production subscription=fixture forge=not-launched zoneMixins=not-loaded lightWaitTicks="+lightWait+"\n";
                System.out.println(report); Files.writeString(Path.of("live-worldgen-result.txt"),report);
                System.out.println("LIVE_FINAL_PHYSICAL "+backend.status());
                done=true; backend.stopped(); server.halt(false);
            }
            maxTickNanos=Math.max(maxTickNanos,System.nanoTime()-started);
            if (tick>3600) throw new AssertionError("live preparation exceeded three-minute tick budget "+backend.status()+" pending="+queue.pendingCount());
        } catch (Throwable failure) {
            done=true; failure.printStackTrace();
            try {Files.writeString(Path.of("live-worldgen-result.txt"),"LIVE_WORLDGEN_FAIL "+failure+"\n");}catch(Exception ignored){}
            if(queue!=null)queue.clear();if(world!=null)world.store.close();server.halt(false);
        }
    }
    private static int physicalRequests() throws Exception {
        Field f=DhGroundObjectPrepareMinecraft.class.getDeclaredField("GENERATION");f.setAccessible(true);
        return ((DhGroundObjectGenerationGate)f.get(null)).count();
    }
    private static Object detachedJob() throws Exception {
        Field f=DhGroundObjectStore.class.getDeclaredField("job");f.setAccessible(true);return f.get(world.store);
    }
    private static int ownTickets(ServerLevel level) throws Exception {
        Field field=DistanceManager.class.getDeclaredField("tickets");field.setAccessible(true);
        it.unimi.dsi.fastutil.longs.Long2ObjectMap<?> map=(it.unimi.dsi.fastutil.longs.Long2ObjectMap<?>)field.get(level.getChunkSource().chunkMap.getDistanceManager());
        int count=0;
        for(Object set:map.values())for(Object entry:(Iterable<?>)set)if(entry instanceof Ticket<?> ticket && ticket.getType().toString().equals("radaraddon_far_objects"))count++;
        return count;
    }
}
