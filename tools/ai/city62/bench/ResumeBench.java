package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelStorageSource;

/** Flat dry, loaded-only remote write phase. run.py compiles the two actual writers against one runtime.
 * No save data, client, Forge events, chunk supply, active protection, wet pond work, Create or final shapes. */
public final class ResumeBench {
    static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE|Block.UPDATE_SUPPRESS_DROPS;
    static final int SEED=1234;
    final ServerLevel world;
    final GameTestServer server;
    final CityPlan plan;
    final CityHeights terrain;
    final BlockState[] palette;
    final CampaignRoadJournal half=new CampaignRoadJournal(100);
    final List<Long> chunks;
    final Set<Long> finished=new HashSet<>();
    final OldCampaignCityWork.Index index;
    final BlockState[] initial;
    final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    final boolean[] done=new boolean[1];
    long expected=Long.MIN_VALUE;
    boolean paced;
    it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap expectedPrior;

    interface Write { int step(CampaignRoadJournal journal,long c,int remaining,Set<Long> built); }

    static void report(String fmt, Object... args) {
        System.out.printf(Locale.ROOT,"RESUME62 "+fmt+"%n",args);
    }

    public static void main(String[] args) {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            var storage=LevelStorageSource.createDefault(Files.createTempDirectory(Path.of("."),"empty-")).createAccess("flat");
            var packs=ServerPacksSource.createPackRepository(storage);
            var test=new TestFunction("city","city","city",100,0,true,h->{});
            var batch=new GameTestBatch("city",List.of(test),null,null);
            try(var server=GameTestServer.create(Thread.currentThread(),storage,packs,List.of(batch),BlockPos.ZERO)) {
                if(!server.initServer()) throw new AssertionError();
                boolean signal33 = args.length>2 && Boolean.parseBoolean(args[2]);
                var b=new ResumeBench(server,Integer.parseInt(args[0]),signal33 || args.length > 1 && Boolean.parseBoolean(args[1]));
                if (signal33) b.paced=false;
                for (int ms:signal33 ? new int[]{33} : b.paced ? new int[]{26,12} : new int[]{33,26,12}) {
                    b.run(false,ms,true); b.run(true,ms,true);
                    for (boolean current:new boolean[]{false,true,true,false}) b.run(current,ms,false);
                }
            }
        } catch(Throwable ex) { ex.printStackTrace(); System.exit(1); }
        System.exit(0);
    }

    ResumeBench(GameTestServer server, int radius, boolean solid) throws Exception {
        paced = solid;
        this.server=server;
        world=server.overworld();
        server.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0,server);
        var p=new CityParams();
        p.radius=radius; p.capital=CityParams.capitalRadius(radius);
        p.province=CityIdentity.mainlandProvince(SEED,0,0);
        int span=CityHeights.span(radius);
        terrain=new CityHeights(-span/2,-span/2,span,63);
        Arrays.fill(terrain.ground,70);
        plan=CityPlanner.plan(terrain,p,0,0,radius+(p.capital?6:12),0,70,SEED);
        if (plan.size()==0) throw new AssertionError("empty city");
        index=new OldCampaignCityWork.Index(plan);
        palette=new BlockState[plan.palette.size()];
        int fallback=0;
        for (int i=0;i<palette.length;i++) {
            String id=plan.palette.get(i);
            if(!id.startsWith("minecraft:")) fallback++;
            palette[i]=BlockStateParser.parseForBlock(world.holderLookup(Registries.BLOCK),CityBlocks.fallback(id),false).blockState();
        }
        chunks=new ArrayList<>(index.byChunk.keySet());
        chunks.sort(Comparator.comparingInt((Long k)->ChunkPos.getZ(k)).thenComparingInt(k->ChunkPos.getX(k)));
        report("radius=%d houses=%d plan=%d chunks=%d fallback=%d",radius,plan.houses.size(),plan.size(),chunks.size(),fallback);
        for(long key:chunks) {
            int x=ChunkPos.getX(key), z=ChunkPos.getZ(key);
            world.setChunkForced(x,z,true);
            world.getChunk(x,z);
            for(int a=x*16;a<x*16+16;a++) for(int b=z*16;b<z*16+16;b++) {
                // A floating one-block test surface lets decorative water run through the void
                // into a later chunk between ticks. Use a solid subgrade for paced comparisons.
                if (solid) for(int y=60;y<70;y++)
                    world.setBlock(pos.set(a,y,b),Blocks.STONE.defaultBlockState(),FLAGS);
                world.setBlock(pos.set(a,70,b),Blocks.GRASS_BLOCK.defaultBlockState(),FLAGS);
            }
        }
        Write original=writer(false);
        OldCampaignConstruction.cityDeadline=System.nanoTime()+120_000_000_000L;
        int n=0;
        for(long key:chunks) {
            for(int i=0;i<64;i++) {
                original.step(half,key,40000,finished);
                if (done[0]) break;
            }
            if (!done[0]) throw new AssertionError("cannot stage "+new ChunkPos(key));
            finished.add(key);
            n+=index.byChunk.get(key).length-1;
            if (n>=plan.size()/2) break;
        }
        initial=new BlockState[plan.size()];
        for (int i=0;i<initial.length;i++) initial[i]=world.getBlockState(at(i));
        report("stagedOps=%d remainingOps=%d finished=%d remainingChunks=%d journal=%d",
                n,plan.size()-n,finished.size(),chunks.size()-finished.size(),half.size());
    }

    BlockPos at(int i) { return pos.set(index.ox[i],index.oy[i],index.oz[i]); }

    Write writer(boolean current) {
        if(current) {
            var work=new NewCampaignCityWork();
            var probe=new NewCampaignRoadGround(world);
            work.unpack(plan); work.heights=terrain; work.remoteWriting=true;
            return (j,c,n,set)->work.write(world,j,probe,c,n,i->palette[i],done,set);
        }
        var work=new OldCampaignCityWork();
        var probe=new OldCampaignRoadGround(world);
        work.unpack(plan); work.heights=terrain; work.remoteWriting=true;
        return (j,c,n,set)->work.write(world,j,probe,c,n,i->palette[i],done,set);
    }

    void run(boolean current,int load,boolean warmup) {
        for (int i=0;i<initial.length;i++)
            if (world.getBlockState(at(i))!=initial[i]) world.setBlock(pos,initial[i],FLAGS);
        var writer=writer(current);
        var journal=new CampaignRoadJournal(100);
        for (var entry:half.prior.long2IntEntrySet()) {
            long key=entry.getLongKey();
            journal.prior.put(key,entry.getIntValue());
            journal.placed.put(key,half.placed.get(key));
        }
        var built=new HashSet<>(finished);
        var times=new ArrayList<Long>();
        var ticks=new ArrayList<Long>();
        int cursor=finished.size(), written=0;
        long previous=0;
        int turns=0,limit=0;
        boolean simulated=load==33;
        long began=System.nanoTime();
        while(cursor<chunks.size()) {
            if (++turns>100000) throw new AssertionError("stuck");
            long spent=simulated ? 22_000_000L : 0;
            if (simulated) previous=33_000_000L;
            long tick=System.nanoTime();
            limit=current?NewCampaignConstruction.start(turns,load,spent,previous)
                         :OldCampaignConstruction.start(turns,load,spent,previous);
            if (limit==0) continue;
            int writes=0;
            while (cursor<chunks.size() && writes<limit &&
                    (current?NewCampaignConstruction.moreCityWork():OldCampaignConstruction.moreCityWork())) {
                long c=chunks.get(cursor);
                if (world.getChunkSource().getChunkNow(ChunkPos.getX(c),ChunkPos.getZ(c))==null)
                    throw new AssertionError("fixture unloaded");
                writes+=writer.step(journal,c,limit-writes,built);
                if (!done[0]) break;
                built.add(c);
                cursor++;
            }
            times.add(System.nanoTime()-tick);
            written+=writes;
            if (!simulated) server.tickChildren(()->false);
            for(int i=0;i<128 && server.pollTask();i++) {}
            previous=simulated ? 33_000_000L+times.get(times.size()-1) : System.nanoTime()-tick;
            ticks.add(previous);
            if (paced) {
                long target = began + turns*50_000_000L;
                long left;
                while ((left=target-System.nanoTime())>0) java.util.concurrent.locks.LockSupport.parkNanos(left);
            }
            if (ticks.size()>10000) throw new AssertionError("stuck");
        }
        long activeWall=System.nanoTime()-began;
        // Report both the actual construction interval and a matched 100-tick observation,
        // including normal world ticks after the last block, so short runs do not hide the tail.
        if (paced && !warmup) {
            int late=0;
            for(int t=turns+1;t<=100;t++) {
                long start=System.nanoTime();
                server.tickChildren(()->false);
                for(int i=0;i<128 && server.pollTask();i++) {}
                if(System.nanoTime()-start>50_000_000L) late++;
                long left;
                while((left=began+t*50_000_000L-System.nanoTime())>0)
                    java.util.concurrent.locks.LockSupport.parkNanos(left);
            }
            report("matched %s signal=%d turns=%d TPS=%.3f tailOver50=%d",current?"new":"old",
                    load,Math.max(100,turns),Math.max(100,turns)*1e9/(System.nanoTime()-began),late);
        }
        long wall=activeWall;
        if (paced) report("paced %s %s signal=%d turns=%d wallMs=%.3f TPS=%.3f",
                warmup?"warm":"test",current?"new":"old",load,turns,wall*1e-6,turns*1e9/wall);
        int placedHash=0,priorHash=0;
        for (var entry:journal.prior.long2IntEntrySet()) {
            long key=entry.getLongKey();
            placedHash+=Long.hashCode(key)^journal.placed.get(key);
            priorHash+=Long.hashCode(key)^entry.getIntValue();
        }
        long hash=((long)placedHash<<32)^(priorHash&0xffffffffL);
        long blockHash=0;
        for (int i=0;i<initial.length;i++) blockHash=31*blockHash+Block.getId(world.getBlockState(at(i)));
        if (expected==Long.MIN_VALUE) {
            expected=hash;
            expectedPrior=new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap(journal.size());
            expectedPrior.defaultReturnValue(-1);
            for (var entry:journal.prior.long2IntEntrySet())
                expectedPrior.put(entry.getLongKey(),entry.getIntValue());
        } else if (expected!=hash) {
            int changes=0;
            for (var entry:journal.prior.long2IntEntrySet()) {
                long key=entry.getLongKey();
                if (expectedPrior.get(key)!=entry.getIntValue() && ++changes<=5)
                    report("changedPrior at=%s was=%s now=%s",BlockPos.of(key),
                            Block.stateById(expectedPrior.get(key)),Block.stateById(entry.getIntValue()));
            }
        }
        Collections.sort(times); Collections.sort(ticks);
        int p=(int)Math.ceil(times.size()*.95)-1;
        report("%s %s load=%dms simulated33=%s turns=%d cap=%d writes=%d journal=%d jhash=%x match=%s bhash=%x active=%d writeMs=%.3f writeP95=%.3f tickP95=%.3f max=%.3f over50=%d",
                warmup?"warm":"test",current?"new":"old",load,simulated,turns,limit,written,journal.size(),hash,expected==hash,
                blockHash,times.size(),times.stream().mapToLong(x->x).sum()*1e-6,times.get(p)*1e-6,
                ticks.get(p)*1e-6,ticks.get(ticks.size()-1)*1e-6,ticks.stream().filter(t->t>50_000_000L).count());
        if(hash!=expected || written==0) throw new AssertionError("journal differs");
    }
}

class CampaignCityFarWork {}
class CampaignCityBuild {
    static BlockState state(String s) { throw new AssertionError("use supplied palette"); }
}
class CampaignFarPreparation {
    static void changed(ServerLevel l,int x,int z) {}
    static void setBlock(ServerLevel l,BlockPos p,BlockState s,int flags) { l.setBlock(p,s,flags); }
}
class CampaignRailBlocks {
    static boolean track(BlockState state) { return false; }
    static BlockState merge(BlockState a,BlockState b) { throw new AssertionError(); }
    static void bind(ServerLevel l,BlockPos p,BlockState state,CityPlan plan) {}
}
class CampaignRoadStyle { static String name(BlockState state) { return state.toString(); } }
class CampaignRoads { static boolean placedByRoads(ServerLevel l,BlockPos p,BlockState state) { return false; } }
class CampaignVillages { static boolean owns(ServerLevel l,BlockPos p) { return false; } }
class CampaignProtection { static boolean locked(ServerLevel l,BlockPos p) { return false; } }
class CampaignBases { static boolean clearable(BlockState state) { return false; } }
class VS2ReflectionHelper { static boolean isShipyardClaimChunk(ServerLevel l,int x,int z) { return false; } }
class CampaignCityData {
    static CampaignCityData get(ServerLevel l) { throw new AssertionError("unexpected built town"); }
    static final int SLOTS=0, BUILT=1;
    int[] state,x,z,radius;
}
