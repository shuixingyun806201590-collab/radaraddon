package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.dh.DhPoiServer;
import com.yourname.radaraddon.dhground.*;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

/** Actual production CityBuild entry and actual six-resident queue, with explicit physical-world and world-path boundaries. */
public final class DurablePondProgressChecks {
    private static final Map<ServerLevel, Scenario> WORLDS = new IdentityHashMap<>();
    private static Unsafe unsafe;
    private static int checks;
    private static Path root;
    private static void check(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
    private static Object get(Object owner, String name) throws Exception { Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(owner); }
    private static void set(Object owner, String name, Object value) throws Exception { Field f = owner.getClass().getDeclaredField(name); f.setAccessible(true); f.set(owner, value); }
    private static Object cityArray(String name) throws Exception { Field f = CampaignCityBuild.class.getDeclaredField(name); f.setAccessible(true); return f.get(null); }
    public static boolean prepare(ServerLevel level, int x, int z, UUID owner, boolean nativeDh) { Scenario s = WORLDS.get(level); return (nativeDh ? s.nativeQueue : s.legacyQueue).prepare(x,z,owner); }
    public static void release(ServerLevel level, int x, int z, UUID owner, boolean nativeDh) { Scenario s = WORLDS.get(level); if(s!=null)(nativeDh ? s.nativeQueue : s.legacyQueue).release(x,z,owner); }
    public static void changed(ServerLevel level, int x, int z) {
        ((CityFarChecks.ProbeLevel)level).changes.add(ChunkPos.asLong(x,z));
        Scenario s=WORLDS.get(level);
        if(s.activeCity<0)return;
        CampaignCityWork work=s.work[s.activeCity];
        try {
            Object ponds=get(work,"ponds");
            if(work.remoteWriting&&get(ponds,"filling")!=null){
                UUID owner=(UUID)get(get(ponds,"dependencies"),"owner");
                QueueProbe q=work.far.nativeDh()?s.nativeQueue:s.legacyQueue;
                check(q.queue.holdsReady(level,x,z,owner,s.tick),"durable write used a loaded chunk without its own READY ticket");
            }
        } catch(Exception failure){throw new AssertionError(failure);}
    }
    public static Path intentFile(ServerLevel level, int city) { return WORLDS.get(level).directory.resolve("city-"+city+".bin"); }
    public static CityPondIdentity identity(ServerLevel level, int city) { Scenario s=WORLDS.get(level);return new CityPondIdentity(1234,77+city,city,s.cities.x[city],s.cities.z[city],64,43); }

    private static final class QueueProbe implements DhGroundObjectPrepareBackend<ServerLevel> {
        final Scenario scenario;
        final DhGroundObjectPrepareQueue<ServerLevel> queue=new DhGroundObjectPrepareQueue<>(this);
        final Map<UUID,Set<Long>> holds=new HashMap<>();
        final Map<Long,Long> physical=new HashMap<>(), acquiredAt=new HashMap<>();
        int offers,releases,dependencyAcquires,peak;
        QueueProbe(Scenario scenario){this.scenario=scenario;}
        boolean prepare(int x,int z,UUID owner){offers++;long chunk=ChunkPos.asLong(x,z);Set<Long> previous=holds.get(owner);check(previous==null||previous.isEmpty()||previous.contains(chunk),"next fill chunk was offered before the old hold was released");boolean offered=queue.offer(scenario.level,x,z,1,scenario.tick,owner);if(offered)holds.computeIfAbsent(owner,o->new HashSet<>()).add(chunk);return offered&&queue.holdsReady(scenario.level,x,z,owner,scenario.tick);}
        void release(int x,int z,UUID owner){releases++;Set<Long> set=holds.get(owner);if(set!=null){set.remove(ChunkPos.asLong(x,z));if(set.isEmpty())holds.remove(owner);}queue.releaseOwner(scenario.level,x,z,owner);}
        void tick(){queue.tick(scenario.tick,2,35);peak=Math.max(peak,queue.activeCount());check(queue.activeCount()<=2+DhGroundObjectPrepareQueue.MAX_READY,"original preparation resident limit exceeded");}
        public boolean wanted(ServerLevel world,int x,int z){return true;}
        public boolean captured(ServerLevel world,int x,int z){return scenario.tick-acquiredAt.getOrDefault(ChunkPos.asLong(x,z),scenario.tick)>=scenario.captureLag;}
        public double millisPerTick(ServerLevel world){return 1;}
        public CompletableFuture<Boolean> acquire(ServerLevel world,int x,int z,long ticket,boolean actual){long chunk=ChunkPos.asLong(x,z);physical.put(chunk,ticket);acquiredAt.put(chunk,scenario.tick);scenario.level.available.add(chunk);if(scenario.fillChunks.contains(chunk))dependencyAcquires++;return CompletableFuture.completedFuture(true);}
        public void ready(ServerLevel world,int x,int z,long tick){}
        public void release(ServerLevel world,int x,int z,long ticket){long chunk=ChunkPos.asLong(x,z);physical.remove(chunk);if(!scenario.preloaded.contains(chunk)&&!scenario.nativeQueue.physical.containsKey(chunk)&&!scenario.legacyQueue.physical.containsKey(chunk))scenario.level.available.remove(chunk);}
        public void failure(ServerLevel world,int x,int z,Throwable failure){throw new AssertionError(failure);}
        int heldCount(){return holds.values().stream().mapToInt(Set::size).sum();}
    }

    private static final class Scenario {
        final CityFarChecks.ProbeLevel level;
        final CampaignSavedData campaign=new CampaignSavedData();
        final CampaignCityData cities=new CampaignCityData();
        final CampaignCityWork[] work;
        final UUID[] constructionOwners;
        final long[] construction;
        final List<CityPondPos>[] positions;
        final boolean[] finishedIntent, startedIntent;
        final QueueProbe nativeQueue,legacyQueue;
        final Set<Long> fillChunks=new HashSet<>(),preloaded=new HashSet<>();
        final Path directory;
        final int count,captureLag;
        long tick;
        int fillWrites, activeCity=-1;
        @SuppressWarnings("unchecked") Scenario(String name,int count,boolean preload,int captureLag,boolean fresh)throws Exception{
            CampaignCityBuild.clear();DhPoiServer.enabled=DhPoiServer.observing=DhPoiServer.budget=true;DhGroundObjectServer.observing=true;DhGroundConfig.cities=DhGroundConfig.generate=true;
            this.count=count;this.captureLag=captureLag;directory=Files.createTempDirectory(root,name+"-");
            level=CityFarChecks.ProbeLevel.create();level.autoReady=false;WORLDS.put(level,this);CampaignSavedData.WORLD.put(level,campaign);
            nativeQueue=new QueueProbe(this);legacyQueue=new QueueProbe(this);
            ServerPlayer player=(ServerPlayer)unsafe.allocateInstance(ServerPlayer.class);Field position=Entity.class.getDeclaredField("position");position.setAccessible(true);position.set(player,new Vec3(-10000,64,-10000));level.nearbyPlayers=List.of(player);
            work=new CampaignCityWork[count];constructionOwners=new UUID[count];construction=new long[count];positions=new List[count];finishedIntent=new boolean[count];startedIntent=new boolean[count];
            CampaignCityWork[] live=(CampaignCityWork[])cityArray("WORK");UUID[] owners=(UUID[])cityArray("OWNERS");
            for(int i=0;i<count;i++){
                int base=i*256;cities.state[i]=CampaignCityData.BUILDING;cities.x[i]=base+8;cities.z[i]=8;cities.radius[i]=64;cities.seed[i]=77+i;cities.planner[i]=43;
                construction[i]=ChunkPos.asLong(base>>4,0);constructionOwners[i]=UUID.randomUUID();owners[i]=constructionOwners[i];
                CampaignCityWork w=new CampaignCityWork();work[i]=live[i]=w;w.phase=5;w.plan=new CityPlan();w.plan.cx=base+8;w.plan.cz=8;w.plan.radius=64;
                w.plan.palette.add(fresh?"minecraft:grass_block":"minecraft:stone");w.ox=new int[]{base+(fresh?15:8)};w.oy=new int[]{64};w.oz=new int[]{1};w.oid=new int[]{0};w.soft=new boolean[]{fresh};w.byChunk.put(construction[i],new int[]{0,0});w.order=new ArrayList<>(List.of(construction[i]));
                int side=CityHeights.span(64);w.heights=new CityHeights(base+8-side/2,8-side/2,side,63);w.heights.set(base+17,1,62,64);
                w.far=new CampaignCityFarWork(level,base+8-side/2,8-side/2,side,constructionOwners[i]);
                List<CityPondPos> selected=new ArrayList<>();for(int y=63;y<=64;y++)for(int x=base+17;x<=base+49;x++){CityPondPos p=new CityPondPos(x,y,1);selected.add(p);level.blocks.put(BlockPos.asLong(x,y,1),Blocks.LAVA.defaultBlockState());fillChunks.add(CityPondDependencies.chunk(p));}
                positions[i]=List.copyOf(selected);
                if(!fresh){CityPondIntentState intent=CityPondIntentState.empty(identity(level,i)).begin(construction[i],new CityPond(CityPondStatus.READY,selected));CityPondIntentStore.save(intentFile(level,i),intent);startedIntent[i]=true;}
            }
            if(preload){preloaded.addAll(fillChunks);for(long chunk:construction)preloaded.add(chunk);level.available.addAll(preloaded);}
            // Establish exactly the old contention state: six READY construction holds, remaining cities pending.
            for(int t=0;t<12;t++){tick++;level.time=tick;for(int i=0;i<count;i++)work[i].far.claim(level,construction[i]);nativeQueue.tick();}
            check(nativeQueue.queue.activeCount()==Math.min(count,6),"initial construction residency did not reproduce old contention");
        }
        void step(int budget)throws Exception{
            tick++;level.time=tick;
            for(int i=0;i<count;i++){
                int before=level.writes;
                activeCity=i;
                try {CampaignCityBuild.tick(level,campaign,cities,i,budget);} finally {activeCity=-1;}
                fillWrites+=level.writes-before;
                CampaignCityPonds ponds=(CampaignCityPonds)get(work[i],"ponds");
                CityPondDependencies<?> deps=(CityPondDependencies<?>)get(ponds,"dependencies");
                check(deps.requestedCount()<=1,"durable fill retained more than its current actual chunk");
                if(get(ponds,"filling")!=null){check(!nativeQueue.holds.containsKey(constructionOwners[i])&&!legacyQueue.holds.containsKey(constructionOwners[i]),"pending durable fill retained unrelated construction lease");}
                CityPondIntentState persisted=CityPondIntentStore.load(intentFile(level,i),identity(level,i));
                if(persisted.pending()!=null){
                    check(new HashSet<>(persisted.pending().blocks()).equals(new HashSet<>(positions[i])),"complete durable component was truncated while waiting or filling");
                    if(!startedIntent[i]){startedIntent[i]=true;check(level.writes==before,"fresh complete intent must be durable before first seal");}
                }else if(startedIntent[i]&&!finishedIntent[i]){
                    finishedIntent[i]=true;
                    check(work[i].byChunk.get(construction[i])[0]==0,"last fill turn also ran ordinary construction before re-claiming its chunk");
                    Set<Long> expected=new HashSet<>();expected.add(construction[i]);for(var pos:positions[i])expected.add(CityPondDependencies.chunk(pos));
                    check(persisted.omittedChunks().containsAll(expected),"completed intent forgot omitted scenery chunks");
                }
            }
            nativeQueue.tick();legacyQueue.tick();
        }
        boolean built(){for(int i=0;i<count;i++)if(cities.state[i]!=CampaignCityData.BUILT)return false;return true;}
        void finish(int limit)throws Exception{
            long start=tick;while(!built()){step(1);if(tick-start>limit)throw new AssertionError("durable cities stalled: active="+nativeQueue.queue.activeCount()+" pending="+nativeQueue.queue.pendingCount()+" writes="+fillWrites);}
            for(int i=0;i<count;i++){check(finishedIntent[i],"construction completed before its durable intent");for(var pos:positions[i])check(level.blocks.get(BlockPos.asLong(pos.x(),pos.y(),pos.z())).is(Blocks.DIRT),"one original pond position was not preserved/filled");}
            check(nativeQueue.heldCount()+legacyQueue.heldCount()==0,"completed cities retain preparation owners");
            System.out.println("PASS durable_city_entry cities="+count+" preloaded="+!preloaded.isEmpty()+" captureLag="+captureLag+" elapsedTicks="+(tick-start)+" peakReadyAndFlight="+nativeQueue.peak+" dependencyAcquires="+nativeQueue.dependencyAcquires+" allBuilt=true");
        }
        int next(int city)throws Exception{Object fill=get(get(work[city],"ponds"),"filling");return fill==null?Integer.MAX_VALUE:(int)get(fill,"next");}
        void awaitPartial(int at)throws Exception{long start=tick;while(next(0)<at||next(0)==Integer.MAX_VALUE){step(1);if(tick-start>500)throw new AssertionError("no partial fill progress");}}
        void noHolds(String message){check(nativeQueue.heldCount()+legacyQueue.heldCount()==0,message);}
        void close(){CampaignCityBuild.clear();nativeQueue.queue.clear();legacyQueue.queue.clear();WORLDS.remove(level);CampaignSavedData.WORLD.remove(level);}
    }

    private static void lifecycle()throws Exception{
        Scenario s=new Scenario("lifecycle",1,true,0,false);s.awaitPartial(1);
        byte[] complete=Files.readAllBytes(intentFile(s.level,0));int next=s.next(0);
        s.campaign.paused=true;s.step(1);s.noHolds("native campaign pause did not release both construction/fill owners");check(s.next(0)==next&&Arrays.equals(complete,Files.readAllBytes(intentFile(s.level,0))),"pause modified complete intent/progress");s.campaign.paused=false;s.awaitPartial(next+1);
        next=s.next(0);DhPoiServer.budget=false;s.step(1);s.noHolds("server pressure retained native fill ticket");check(s.next(0)==next,"pressure did not pause fill");DhPoiServer.budget=true;s.awaitPartial(next+1);
        next=s.next(0);s.campaign.enabled=false;s.step(1);s.noHolds("native disabled campaign gate retained fill ticket");check(s.next(0)==next,"disabled native job progressed");s.campaign.enabled=true;s.awaitPartial(next+1);
        DhPoiServer.enabled=false;s.step(1);check(s.nativeQueue.heldCount()==0,"mode switch released through wrong native backend");check(s.work[0].far!=null&&!s.work[0].far.nativeDh(),"legacy viewer did not select the original backend");s.awaitPartial(s.next(0)+1);
        // Near loaded-only continuation releases the remote owner and performs no further preparation offers.
        DhGroundObjectServer.observing=false;ServerPlayer p=s.level.nearbyPlayers.get(0);Field position=Entity.class.getDeclaredField("position");position.setAccessible(true);position.set(p,new Vec3(s.cities.x[0],64,s.cities.z[0]));int offers=s.nativeQueue.offers+s.legacyQueue.offers;
        next=s.next(0);s.step(1);s.noHolds("near continuation retained a remote dependency");check(s.next(0)>next&&s.nativeQueue.offers+s.legacyQueue.offers==offers,"near continuation acquired a remote preparation ticket");
        // Drop only the transient cursor, as a reload does: the complete saved component remains, including already filled cells.
        Object old=get(s.work[0],"ponds");s.work[0].releasePondDependencies();set(s.work[0],"ponds",new CampaignCityPonds());check(Arrays.equals(complete,Files.readAllBytes(intentFile(s.level,0))),"transient reset lost durable intent");
        position.set(p,new Vec3(-10000,64,-10000));DhPoiServer.enabled=DhPoiServer.observing=true;DhGroundObjectServer.observing=true;
        s.step(1);check(get(get(s.work[0],"ponds"),"filling")!=null,"saved complete intent did not reload");
        CampaignCityBuild.clear();s.noHolds("clear did not release original-world pond tickets");check(Arrays.equals(complete,Files.readAllBytes(intentFile(s.level,0))),"clear modified durable intent");
        // Restore the same production work array after the clear boundary, then finish the persisted fill.
        ((CampaignCityWork[])cityArray("WORK"))[0]=s.work[0];((UUID[])cityArray("OWNERS"))[0]=s.constructionOwners[0];s.finish(1500);s.close();
        System.out.println("PASS durable_intent_pause_pressure_disable_backend_near_reload_clear");
    }
    public static void main(String[] args)throws Exception{
        root=Path.of(args[0]);Files.createDirectories(root);Field f=Unsafe.class.getDeclaredField("theUnsafe");f.setAccessible(true);unsafe=(Unsafe)f.get(null);Field u=CityFarChecks.class.getDeclaredField("unsafe");u.setAccessible(true);u.set(null,unsafe);
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();CityFarChecks.fluidCaches();BuiltInRegistries.FLUID.bindTags(Map.of(FluidTags.WATER,List.of(Fluids.WATER.builtInRegistryHolder(),Fluids.FLOWING_WATER.builtInRegistryHolder()),FluidTags.LAVA,List.of(Fluids.LAVA.builtInRegistryHolder(),Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        Scenario six=new Scenario("six",6,false,0,false);six.finish(3000);six.close();
        Scenario eight=new Scenario("eight-loaded",8,true,0,false);eight.finish(3000);eight.close();
        Scenario grace=new Scenario("eight-capture-grace",8,true,300,false);grace.finish(6000);grace.close();
        Scenario fresh=new Scenario("fresh-selection",1,true,0,true);fresh.finish(2000);fresh.close();
        lifecycle();System.out.println("PASS DurablePondProgressChecks assertions="+checks+" actualCityBuild=true actualQueue=true actualIntentStore=true officialMC=true liveForgeDH=false");
    }
}
