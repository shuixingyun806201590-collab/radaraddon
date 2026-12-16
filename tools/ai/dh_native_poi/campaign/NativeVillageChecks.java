package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dh.DhPoiServer;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

/** Production cursors and writer on actual Minecraft types; only world/service I/O is a probe boundary. */
public final class NativeVillageChecks {
    private static Unsafe unsafe;
    private static int checks;
    private static void check(boolean condition,String why){checks++;if(!condition)throw new AssertionError(why);}
    private static <T>T allocate(Class<T> type){try{return type.cast(unsafe.allocateInstance(type));}catch(Exception failure){throw new AssertionError(failure);}}
    public static final class ProbeLevel extends ServerLevel {
        Map<Long,BlockState> blocks;Set<Long> available,protectedCells,changes;Map<UUID,Set<Long>> holds;ProbeChunks chunks;CampaignVillageData data;boolean autoReady;int reads,writes,claims,releases,maxHeld;
        private ProbeLevel(){super(null,null,null,null,null,null,null,false,0L,List.of(),false,null);}
        static ProbeLevel create(){ProbeLevel l=allocate(ProbeLevel.class);l.blocks=new HashMap<>();l.available=new HashSet<>();l.protectedCells=new HashSet<>();l.changes=new HashSet<>();l.holds=new HashMap<>();l.chunks=allocate(ProbeChunks.class);l.chunks.level=l;l.chunks.values=new HashMap<>();l.data=new CampaignVillageData();l.autoReady=true;return l;}
        void require(int x,int z){if(!available.contains(ChunkPos.asLong(x>>4,z>>4)))throw new AssertionError("unprepared read "+x+","+z);reads++;}
        @Override public BlockState getBlockState(BlockPos p){require(p.getX(),p.getZ());return blocks.getOrDefault(p.asLong(),p.getY()<=63?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState());}
        @Override public boolean setBlock(BlockPos p,BlockState s,int flags){require(p.getX(),p.getZ());blocks.put(p.asLong(),s);writes++;return true;}
        @Override public ServerChunkCache getChunkSource(){return chunks;}
        @Override public int getMinBuildHeight(){return -64;}
        @Override public int getMaxBuildHeight(){return 320;}
        @Override public ResourceKey<Level> dimension(){return Level.OVERWORLD;}
        @Override public long getSeed(){return 1234;}
    }
    public static final class ProbeChunks extends ServerChunkCache {
        ProbeLevel level;Map<Long,ProbeChunk> values;
        private ProbeChunks(){super(null,null,null,null,null,null,0,0,false,null,null,null);}
        @Override public LevelChunk getChunkNow(int x,int z){long key=ChunkPos.asLong(x,z);if(!level.available.contains(key))return null;return values.computeIfAbsent(key,k->{ProbeChunk c=allocate(ProbeChunk.class);c.level=level;c.cx=x;c.cz=z;return c;});}
    }
    public static final class ProbeChunk extends LevelChunk {
        ProbeLevel level;int cx,cz;
        private ProbeChunk(){super(null,new ChunkPos(0,0));}
        @Override public BlockState getBlockState(BlockPos p){return level.getBlockState(p);}
        @Override public BlockEntity getBlockEntity(BlockPos p){return null;}
        @Override public int getHeight(Heightmap.Types kind,int x,int z){level.require(cx*16+x,cz*16+z);return 63;}
    }
    public static boolean prepare(ServerLevel raw,int cx,int cz,UUID owner){ProbeLevel l=(ProbeLevel)raw;l.claims++;long key=ChunkPos.asLong(cx,cz);l.holds.computeIfAbsent(owner,o->new HashSet<>()).add(key);l.maxHeld=Math.max(l.maxHeld,l.holds.values().stream().mapToInt(Set::size).sum());if(l.autoReady)l.available.add(key);return l.available.contains(key);}
    public static void release(ServerLevel raw,int cx,int cz,UUID owner){ProbeLevel l=(ProbeLevel)raw;l.releases++;Set<Long> owned=l.holds.get(owner);if(owned!=null){owned.remove(ChunkPos.asLong(cx,cz));if(owned.isEmpty())l.holds.remove(owner);}}
    public static void changed(ServerLevel raw,int cx,int cz){((ProbeLevel)raw).changes.add(ChunkPos.asLong(cx,cz));}
    private static CampaignNode node(){CampaignNode n=new CampaignNode();n.id=2;n.zone=0;n.pos=new Vec3(1000,64,1000);n.type="DEPOT";return n;}
    private static String json(CampaignClusterPiece piece){StringBuilder b=new StringBuilder("{\"schema\":1,\"title\":\"probe\",\"size\":[").append(piece.width()).append(",2,").append(piece.depth()).append("],\"entrance\":[").append(piece.doorX()).append(",0,0],\"palette\":[\"minecraft:cobblestone\"],\"blocks\":[");boolean first=true;for(int x=0;x<piece.width();x++)for(int z=0;z<piece.depth();z++){if(!first)b.append(',');first=false;b.append('[').append(x).append(",0,").append(z).append(",0]");}return b.append("]}").toString();}
    private static CampaignVillageTemplateSource source(CampaignVillageSite site){CampaignClusterPlan layout=CampaignVillageClusters.plan(site.type,site.layoutSeed);return id->{CampaignClusterPiece p=layout.pieces().stream().filter(piece->piece.id().equals(id)).findFirst().orElseThrow();return new CampaignVillageTemplateLoad(new StringReader(json(p)),s->Blocks.COBBLESTONE.defaultBlockState());};}
    private static Object field(Object value,String name)throws Exception{Field f=value.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(value);}
    private static boolean step(CampaignVillageFarJob job,CampaignSavedData campaign,CampaignVillageData data,CampaignNode node)throws Exception{Method m=CampaignVillageFarJob.class.getDeclaredMethod("step",CampaignSavedData.class,CampaignVillageData.class,CampaignNode.class);m.setAccessible(true);try{return (boolean)m.invoke(job,campaign,data,node);}catch(java.lang.reflect.InvocationTargetException failure){throw new AssertionError(failure.getCause());}}
    private static void finish(CampaignVillageFarJob job,CampaignSavedData campaign,CampaignVillageData data,CampaignNode node){int ticks=0;while(!job.done()){campaign.clock++;job.tick(campaign,data,node);if(++ticks>20000)throw new AssertionError("planner did not finish");}}
    private static void streamingAndBounds()throws Exception{
        CampaignClusterPiece p=CampaignVillageClusters.plan("DEPOT",1).pieces().get(0);CampaignVillageTemplateLoad load=new CampaignVillageTemplateLoad(new StringReader(json(p)),s->Blocks.COBBLESTONE.defaultBlockState());int steps=0;while(!load.step()){check(load.result==null,"template withheld until complete");if(++steps>10000)throw new AssertionError("template stalls");}check(steps>p.width()*p.depth(),"template decode split per entry");check(load.result.blocks.size()==p.width()*p.depth(),"template cells preserved");load.close();
        String invalid="{\"schema\":1,\"size\":[46,2,1],\"entrance\":[0,0,0],\"palette\":[\"minecraft:stone\"],\"blocks\":[]}";
        boolean refused=false;try(var bad=new CampaignVillageTemplateLoad(new StringReader(invalid),s->Blocks.STONE.defaultBlockState())){for(int i=0;i<20;i++)bad.step();}catch(java.io.IOException expected){refused=true;}check(refused,"oversized template refused");
        CampaignVillagePlan plan=new CampaignVillagePlan();BlockPos a=new BlockPos(-3,10,7),b=a.above();plan.put(a,Blocks.STONE.defaultBlockState());plan.put(b,Blocks.COBBLESTONE.defaultBlockState());check(plan.top(-3,7,0)==11,"indexed highest planned solid");plan.put(b,Blocks.AIR.defaultBlockState());check(plan.top(-3,7,0)==10,"air replacement lowers index");
        for(int i=0;i<CampaignVillagePlan.MAX_CELLS-2;i++)plan.put(new BlockPos(i+100,2,0),Blocks.STONE.defaultBlockState());refused=false;try{plan.put(new BlockPos(-100,2,0),Blocks.STONE.defaultBlockState());}catch(IllegalStateException expected){refused=true;}check(refused,"plan total bound enforced");
    }
    private static void remotePlanAndPendingLastEntry()throws Exception{
        ProbeLevel l=ProbeLevel.create();CampaignSavedData campaign=new CampaignSavedData();CampaignNode n=node();campaign.nodes.put(n.id,n);CampaignVillageSite site=CampaignVillages.site(l,l.data,n);
        CampaignVillageFarJob choose=new CampaignVillageFarJob(l,campaign,l.data,n,site,source(site));finish(choose,campaign,l.data,n);
        check(site.clusterChosen&&site.writes.isEmpty()&&l.writes==0,"candidate commits location only, no dry-run world writes");check(!n.placed&&!n.placing&&n.blocks.isEmpty(),"static siting cannot activate weapons");check(l.holds.isEmpty()&&l.maxHeld<=4,"candidate releases bounded exact chunk set");
        CampaignVillageFarJob job=new CampaignVillageFarJob(l,campaign,l.data,n,site,source(site));int steps=0;while((int)field(job,"phase")!=10){step(job,campaign,l.data,n);if(++steps>100000)throw new AssertionError("module plan stalls");}
        CampaignVillagePlan plan=(CampaignVillagePlan)field(job,"plan");List<?> journal=(List<?>)field(job,"journal");check(plan.size()>1,"real static module plan produced");while(journal.size()<plan.size()-1){step(job,campaign,l.data,n);if(++steps>150000)throw new AssertionError("journal stalls");}
        l.available.clear();l.autoReady=false;int before=journal.size();check(!step(job,campaign,l.data,n)&&journal.size()==before&&site.writes.isEmpty(),"last missing entry cannot publish a partial expected-state journal");
        l.autoReady=true;check(step(job,campaign,l.data,n)&&journal.size()==plan.size(),"last entry resumes exactly once");step(job,campaign,l.data,n);job.close();
        check(site.slot==1&&site.writes.size()==plan.size()&&l.writes==0,"complete journal publishes before first placement");
        CampaignVillageWrite edited=site.writes.get(0);l.blocks.put(edited.pos().asLong(),Blocks.DIAMOND_BLOCK.defaultBlockState());CampaignVillageWrite protectedWrite=site.writes.get(1);l.protectedCells.add(protectedWrite.pos().asLong());
        CampaignVillageAccess writer=new CampaignVillageAccess(l,campaign,l.data,UUID.randomUUID());int placementTicks=0;
        while(site.cursor<site.writes.size()){BlockPos next=site.writes.get(site.cursor).pos();writer.ready(next.getX(),next.getZ(),next.getX(),next.getZ());CampaignVillages.place(l,campaign,n,l.data,site,500000);if(++placementTicks>10000)throw new AssertionError("writer stalled");}writer.release();
        check(l.getBlockState(edited.pos()).is(Blocks.DIAMOND_BLOCK),"intervening player edit survives remote placement");check(!site.owned.contains(protectedWrite.pos().asLong()),"locked position skipped even after preflight");check(!l.changes.isEmpty(),"real static placement refreshes DH");check(!n.placed&&!n.placing&&n.blocks.isEmpty(),"placement still leaves weapons inactive");
        int writes=l.writes;CampaignVillages.place(l,campaign,n,l.data,site,500000);check(l.writes==writes,"completed journal never respawns writes");
    }
    private static void missingAndCancellation()throws Exception{
        ProbeLevel l=ProbeLevel.create();l.autoReady=false;CampaignSavedData campaign=new CampaignSavedData();CampaignNode n=node();campaign.nodes.put(n.id,n);CampaignVillageSite site=CampaignVillages.site(l,l.data,n);CampaignVillageFarJob job=new CampaignVillageFarJob(l,campaign,l.data,n,site,source(site));
        finish(job,campaign,l.data,n);check(l.reads==0&&l.writes==0&&site.writes.isEmpty(),"missing FULL chunk never causes synchronous terrain reads or writes");check(l.holds.isEmpty()&&site.retry>campaign.clock,"stalled prep releases tickets and backs off");
        l=ProbeLevel.create();campaign=new CampaignSavedData();n=node();campaign.nodes.put(n.id,n);site=CampaignVillages.site(l,l.data,n);site.writes.add(new CampaignVillageWrite(new BlockPos(1000,63,1000),Blocks.STONE.defaultBlockState(),Blocks.COBBLESTONE.defaultBlockState(),false));l.autoReady=false;
        CampaignVillageFarWork.maintain(l,campaign);CampaignVillageFarWork.tick(l,campaign,l.data);check(!l.holds.isEmpty()&&site.cursor==0,"far writer waits with an exact pending chunk");
        campaign.clock=CampaignVillageFarJob.WAIT_TICKS;CampaignVillageFarWork.tick(l,campaign,l.data);check(l.holds.isEmpty()&&site.cursor==0&&site.retry>campaign.clock,"stalled write chunk backs off without consuming its journal");campaign.clock=site.retry;
        CampaignVillageFarWork.maintain(l,campaign);CampaignVillageFarWork.tick(l,campaign,l.data);
        DhPoiServer.viewer=false;CampaignVillageFarWork.maintain(l,campaign);check(l.holds.isEmpty()&&site.cursor==0,"viewer loss releases without consuming saved write");DhPoiServer.viewer=true;
        CampaignVillageFarWork.maintain(l,campaign);CampaignVillageFarWork.tick(l,campaign,l.data);campaign.paused=true;CampaignVillageFarWork.maintain(l,campaign);check(l.holds.isEmpty(),"campaign pause releases preparation");campaign.paused=false;
        CampaignVillageFarWork.maintain(l,campaign);CampaignVillageFarWork.tick(l,campaign,l.data);n.pos=n.pos.add(16,0,0);CampaignVillageFarWork.maintain(l,campaign);check(l.holds.isEmpty(),"node relocation cancels old anchor lease");CampaignVillageFarWork.clear(l);
        int claims=l.claims;CampaignRoadQuery.ready=false;CampaignVillageFarWork.tick(l,campaign,l.data);check(l.claims==claims,"cold road caches do not trigger far world work");CampaignRoadQuery.ready=true;
    }
    private static void selectedSiteContinuation() throws Exception {
        ProbeLevel l=ProbeLevel.create();
        CampaignSavedData d=new CampaignSavedData();
        CampaignNode n=node(); d.nodes.put(n.id,n);
        CampaignVillageSite site=CampaignVillages.site(l,l.data,n);
        finish(new CampaignVillageFarJob(l,d,l.data,n,site,source(site)),d,l.data,n);
        check(site.clusterChosen && site.slot==0 && site.writes.isEmpty(),"selected site ready for near handoff");
        int x=site.clusterX,z=site.clusterZ,q=site.clusterQuarter;
        n.placed=true;
        CampaignConstruction.active=CampaignConstruction.spare=true;
        CampaignBases.distance=50;
        try {
            // Ensure this branch can start off the old once-per-second boundary. Stop before
            // any resource I/O and substitute the same template source used by the remote test.
            d.clock+=d.clock%20==19?2:1;
            CampaignBudget.nanos=0;
            CampaignVillages.tick(l,d);
            Field pending=VillageContinuation.class.getDeclaredField("job");
            pending.setAccessible(true);
            CampaignVillageFarJob job=(CampaignVillageFarJob)pending.get(null);
            check(job!=null && job.site==site && job.access.residentFirst,"near preflight adopts chosen site");
            Field templates=CampaignVillageFarJob.class.getDeclaredField("source");
            templates.setAccessible(true);templates.set(job,source(site));
            CampaignBudget.nanos=Long.MAX_VALUE;
            l.available.clear(); l.autoReady=false;
            int reads=l.reads;
            for(int turn=0;turn<100 && l.holds.isEmpty();turn++){d.clock++;CampaignVillages.tick(l,d);}
            check(!l.holds.isEmpty() && l.reads==reads && site.writes.isEmpty(),"preflight defers a missing chunk");
            CampaignConstruction.spare=false;d.clock++;CampaignVillages.tick(l,d);
            check(l.holds.isEmpty() && pending.get(null)==job && site.slot==0,"pressure releases holds without discarding selected preflight");
            CampaignConstruction.spare=true;l.autoReady=true;
            for(int turn=0;turn<1000 && site.slot==0;turn++){d.clock++;CampaignVillages.tick(l,d);}
            check(site.slot==1 && site.cursor==0 && site.writes.size()>1 && l.writes==0,"resumed preflight publishes one complete journal");
            check(x==site.clusterX && z==site.clusterZ && q==site.clusterQuarter,"no reselection or rotation on handoff");
            check(l.holds.isEmpty() && pending.get(null)==null,"completed preflight retires its holds");

            l.available.clear();l.autoReady=false;
            BlockPos next=site.writes.get(0).pos();
            long key=ChunkPos.asLong(next.getX()>>4,next.getZ()>>4);
            d.clock++;CampaignVillages.tick(l,d);
            check(site.cursor==0 && l.holds.size()==1 && l.holds.values().iterator().next().equals(Set.of(key)),
                    "missing write cell borrows exactly its own chunk");
            d.paused=true;CampaignVillages.tick(l,d);
            check(l.holds.isEmpty() && site.cursor==0 && l.writes==0,"pause releases pending write ticket");
            l.available.add(key);d.paused=false;CampaignBudget.nanos=0;
            d.clock++;CampaignVillages.tick(l,d);
            check(site.cursor==1 && l.writes==1 && site.owned.contains(next.asLong()),"resume accepts one cell with exhausted time slice");
            int size=site.writes.size();
            d.paused=true;CampaignVillages.tick(l,d);
            check(site.cursor==1 && site.writes.size()==size && l.writes==1,"pause preserves partially consumed journal");
            d.paused=false; l.autoReady=true;CampaignBudget.nanos=Long.MAX_VALUE;
            int turns=0;
            while(site.cursor<size && ++turns<=1000){
                int before=site.cursor;
                d.clock++;CampaignVillages.tick(l,d);
                check(site.cursor-before<=20*CampaignVillages.BLOCKS_PER_TICK,"near placement cap");
            }
            check(site.cursor==size && site.slot==1 && l.writes==size && site.owned.size()==size,
                    "remaining writes resume exactly once");
            check(l.holds.isEmpty() && l.changes.contains(key),"near resume releases holds and refreshes DH");
        } finally {
            VillageContinuation.clear(l);CampaignVillageFarWork.clear(l);
            CampaignBudget.nanos=Long.MAX_VALUE;CampaignBases.distance=1000;
            CampaignConstruction.active=CampaignConstruction.spare=false;
        }
    }
    private static void backgroundIo()throws Exception{
        var entered=new java.util.concurrent.CountDownLatch(1);var unblock=new java.util.concurrent.CountDownLatch(1);var executed=new java.util.concurrent.atomic.AtomicInteger();
        CampaignVillageTemplateRead blocked=CampaignVillageTemplateIo.submit(()->{entered.countDown();unblock.await();return "{}";},new java.util.concurrent.atomic.AtomicBoolean());
        check(entered.await(2,java.util.concurrent.TimeUnit.SECONDS),"single resource worker started");
        CampaignVillageTemplateLoad load=new CampaignVillageTemplateLoad(blocked,s->Blocks.STONE.defaultBlockState());
        long started=System.nanoTime();check(!load.step()&&!load.progressed(),"main tick polls blocked reader without advancing parse");check(System.nanoTime()-started<1_000_000_000L,"blocked resource read does not block caller");
        CampaignVillageTemplateRead queued=CampaignVillageTemplateIo.submit(()->{executed.incrementAndGet();return "{}";},new java.util.concurrent.atomic.AtomicBoolean());queued.close();load.close();
        CampaignVillageTemplateRead retained=CampaignVillageTemplateIo.submit(()->{executed.incrementAndGet();return "{}";},new java.util.concurrent.atomic.AtomicBoolean());
        boolean refused=false;try{CampaignVillageTemplateIo.submit(()->"{}",new java.util.concurrent.atomic.AtomicBoolean());}catch(java.io.IOException expected){refused=true;}
        check(refused,"stuck reader retains one physical worker and one queued request, no replacement thread");
        unblock.countDown();check(retained.future.get(2,java.util.concurrent.TimeUnit.SECONDS).equals("{}")&&executed.get()==1,"cancelled queued read is removed; retained request resumes on same worker");retained.close();
    }
    public static void main(String[] args)throws Exception{SharedConstants.tryDetectVersion();Bootstrap.bootStrap();Field f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);unsafe=(Unsafe)f.get(null);streamingAndBounds();backgroundIo();remotePlanAndPendingLastEntry();missingAndCancellation();selectedSiteContinuation();System.out.println("PASS NativeVillageChecks "+checks+" checks; official MC types with explicit world/service boundaries, no live Forge/DH claim");}
}
