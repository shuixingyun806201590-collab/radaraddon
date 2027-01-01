package com.yourname.radaraddon.campaign;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityStation;
import com.yourname.radaraddon.campaign.rail.RailJunction;
import com.yourname.radaraddon.campaign.rail.TrunkRailPlanner;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.worldgen.continent.ContinentTerrain;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** A one-time installation over V9's existing ballast. Only loaded FULL chunks
 * participate. Construction, stations and the campaign rail journal are independent. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CampaignTrunkRails {
    private CampaignTrunkRails() {}

    private static final String MARKER="radaraddonTrunkRails1";
    private static final int CAP=8192;
    // Number of columns already visited in the frozen order, or -1 once finished.
    // Preserve empty positions after a player dismantles track, including a curve end.
    private static final Cache<LevelChunk,Integer> installed=CacheBuilder.newBuilder()
            .weakKeys().maximumSize(65536).build();
    private static final Long2LongLinkedOpenHashMap work=new Long2LongLinkedOpenHashMap();
    private static final BlockState[] states=new BlockState[32];
    private static ServerLevel owner;
    private static ContinentTrunkNet source;
    private static CompletableFuture<TrunkRailIndex> pending;
    private static TrunkRailIndex index;

    private static LevelChunk full(ChunkAccess chunk) {
        if (chunk instanceof ImposterProtoChunk wrapped) return wrapped.getWrapped();
        return chunk instanceof LevelChunk loaded ? loaded : null;
    }

    @SubscribeEvent public static void read(ChunkDataEvent.Load event) {
        int progress=event.getData().getInt(MARKER);
        if (progress==0) return;
        LevelChunk chunk=full(event.getChunk());
        if (chunk!=null) installed.put(chunk,progress);
    }

    @SubscribeEvent public static void write(ChunkDataEvent.Save event) {
        LevelChunk chunk=full(event.getChunk());
        Integer progress=chunk==null ? null : installed.getIfPresent(chunk);
        if (progress!=null) event.getData().putInt(MARKER,progress);
    }

    private static boolean live(ServerLevel level) {
        return level!=null && VS2ReflectionHelper.isLiveMinecraftLevel(level)
                && level.dimension()==Level.OVERWORLD && level.getServer().isSameThread();
    }

    private static void enter(ServerLevel level) {
        if (owner==level) return;
        if (owner!=null) reset();
        owner=level;
    }

    private static void enqueue(ServerLevel level,long key,boolean priority) {
        if (!live(level)) return;
        enter(level);
        if (index!=null && source==CampaignTrunkRoads.net()) {
            var part=index.chunks.get(key);
            if (part==null || part.finished()) return;
        }
        if (work.size()>=CAP && !work.containsKey(key)) {
            if (!priority) return;
            work.removeLastLong();
        }
        if (priority) work.putAndMoveToFirst(key,level.getGameTime());
        else work.putIfAbsent(key,level.getGameTime());
    }

    @SubscribeEvent public static void load(ChunkEvent.Load event) {
        // The event can precede FULL. No block inspection or world access here.
        if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk)
            arrived(level,event.getChunk().getPos());
    }

    @SubscribeEvent public static void watch(ChunkWatchEvent.Watch event) {
        arrived(event.getLevel(),event.getPos());
    }

    private static void arrived(ServerLevel level,ChunkPos pos) {
        if (!live(level)) return;
        long key=pos.toLong();
        enqueue(level,key,false);
        if (index==null || index.chunks.isEmpty()) return;
        // A girder can be in the adjacent chunk. A 32 m curve can also
        // cross a diagonal or second chunk after the original work expired.
        for (int dx=-2;dx<=2;dx++) for(int dz=-2;dz<=2;dz++) {
            var waiting=index.chunks.get(ChunkPos.asLong(pos.x+dx,pos.z+dz));
            if (waiting!=null && waiting.support()==key) enqueue(level,waiting.key,true);
        }
    }

    @SubscribeEvent public static void leave(ChunkEvent.Unload event) {
        if (event.getLevel()==owner && live(owner)) work.remove(event.getChunk().getPos().toLong());
    }

    static BlockState track(int mask,boolean turn) {
        int slot=mask*2+(turn ? 1 : 0);
        if (states[slot]==null) {
            // CityBlocks.alternative selects Create if the wood track is absent.
            states[slot]=CampaignCityBuild.state(CityStation.TRACK_BLOCK+"[shape="+RailJunction.shape(mask)
                    +",turn="+turn+",waterlogged=false]");
        }
        return states[slot];
    }

    private static TrunkRailIndex plan(ContinentTrunkNet net) {
        var build=TrunkRailPlanner.plan(net);
        if (!build.reached) {
            RadarAddonMod.LOGGER.warn("V9 railway plan incomplete, leaving ballast intact: {}",
                    build.log.subList(0,Math.min(8,build.log.size())));
            return TrunkRailIndex.EMPTY;
        }
        var result=new TrunkRailIndex(build,net);
        RadarAddonMod.LOGGER.info("V9 railway plan: {} tracks, {} curves, {} chunks",
                build.track.size(),build.curves.size(),result.chunks.size());
        return result;
    }

    private static TrunkRailIndex current(ServerLevel level) {
        if (!live(level)) return TrunkRailIndex.EMPTY;
        enter(level);
        var guide=ContinentTerrain.guide();
        // Unpublished terrain and a completed world without continental generation
        // are different states. Keep early load events while the snapshot is pending.
        if (guide==null && TerrainWorldSnapshot.capture(level.getServer(),level.getSeed())==null) return null;
        var net=guide==null ? ContinentTrunkNet.EMPTY : guide.trunks();
        if (net!=source) {
            if (pending!=null) pending.cancel(false);
            source=net;
            pending=null;
            index=null;
            if (net.lines().isEmpty() || !CampaignRailBlocks.track(track(1,false))
                    || !CampaignRailBlocks.track(track(1,true))) index=TrunkRailIndex.EMPTY;
            else pending=CompletableFuture.supplyAsync(()->plan(net),Util.backgroundExecutor());
        }
        if (pending!=null && pending.isDone()) {
            try { index=pending.join(); }
            catch (CompletionException error) {
                RadarAddonMod.LOGGER.error("V9 rail planning failed, leaving ballast intact",error.getCause());
                index=TrunkRailIndex.EMPTY;
            }
            pending=null;
        }
        return index;
    }

    /** Read-only chunk keys. Null while planning, empty for chunks without external endpoints. */
    public static long[] partners(ServerLevel level,int cx,int cz) {
        var data=current(level);
        if (data==null) return null;
        var part=data.chunks.get(ChunkPos.asLong(cx,cz));
        return part==null ? TrunkRailIndex.NONE : part.partners;
    }

    /** Caller owns the FULL lease. A successful query never issues a load. */
    public static boolean ready(ServerLevel level,int cx,int cz) {
        var data=current(level);
        if (data==null) return false;
        var part=data.chunks.get(ChunkPos.asLong(cx,cz));
        if (part==null || part.ready()) return true;
        enqueue(level,part.key,true);
        return false;
    }

    public static boolean linked(ServerLevel level,int cx,int cz,long other) {
        var data=current(level);
        if (data==null) return false;
        var part=data.chunks.get(ChunkPos.asLong(cx,cz));
        if (part==null || part.linked(other)) return true;
        enqueue(level,part.key,true);
        enqueue(level,other,true);
        return false;
    }

    /** Extra FULL neighbour required by Create's updateGirders on orthogonal axes. */
    public static long support(ServerLevel level,int cx,int cz) {
        var data=current(level);
        var part=data==null ? null : data.chunks.get(ChunkPos.asLong(cx,cz));
        return part==null ? Long.MIN_VALUE : part.support();
    }

    static long girderNeighbour(int x,int z,int axis) {
        int cx=x>>4,cz=z>>4;
        if (axis==1 && ((z&15)==0 || (z&15)==15)) return ChunkPos.asLong(cx,cz+((z&15)==0 ? -1 : 1));
        if (axis==2 && ((x&15)==0 || (x&15)==15)) return ChunkPos.asLong(cx+((x&15)==0 ? -1 : 1),cz);
        return Long.MIN_VALUE;
    }

    private static boolean supported(ServerLevel level,TrunkRailChunk part,BlockPos pos,BlockState rail,TrunkRailLink link) {
        int axes=CampaignRailBlocks.axes(rail);
        for (int bit=1;bit<=2;bit<<=1) {
            if ((axes&bit)==0) continue;
            long side=girderNeighbour(pos.getX(),pos.getZ(),bit);
            if (side!=Long.MIN_VALUE && resident(level,side)==null) {
                part.await(side,link);
                return false;
            }
        }
        return true;
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || event.level!=owner || work.isEmpty() || !live(owner)) return;
        var data=current(owner);
        if (data==null) return;
        if (data.chunks.isEmpty()) { work.clear(); return; }
        long now=owner.getGameTime();
        double ms=owner.getServer().getAverageTickTime();
        boolean busy=!Double.isFinite(ms) || ms>35;
        if (busy && (now&3)!=0) return;
        long deadline=System.nanoTime()+(busy ? 100_000L : 450_000L);
        int quota=busy ? 3 : 12;
        for (int i=Math.min(24,work.size());i>0 && quota>0 && System.nanoTime()<deadline;i--) {
            long key=work.firstLongKey();
            long since=work.getAndMoveToLast(key);
            var part=data.chunks.get(key);
            if (part==null || part.finished()) { work.remove(key); continue; }
            LevelChunk chunk=resident(owner,key);
            long side=part.support();
            if (chunk==null || side!=Long.MIN_VALUE && resident(owner,side)==null) {
                if (now-since>80) work.remove(key);
                continue;
            }
            part.await(Long.MIN_VALUE,null);
            if (!part.placed) quota-=lay(owner,chunk,part,quota,deadline);
            if (!part.placed || quota<=0 || System.nanoTime()>=deadline) continue;
            if (join(owner,part,now)) break; // at most one pair of block entities per tick
            if (part.retrying(now) || part.support()!=Long.MIN_VALUE) continue;
            work.remove(key); // a later load at either end resumes unpaired curves
        }
    }

    private static LevelChunk resident(ServerLevel level,long key) {
        int x=ChunkPos.getX(key),z=ChunkPos.getZ(key);
        return CampaignConstruction.valid(level,x,z) ? level.getChunkSource().getChunkNow(x,z) : null;
    }

    private static boolean protectedAt(ServerLevel level,BlockPos pos) {
        return level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || CampaignProtection.locked(level,pos) || CampaignVillages.owns(level,pos)
                || CampaignRoadGround.inBuiltTown(level,pos);
    }

    static boolean ballast(BlockState state) {
        return state.is(Blocks.GRAVEL) || state.is(Blocks.POLISHED_DEEPSLATE) || state.is(Blocks.POLISHED_ANDESITE);
    }

    static BlockState replacement(BlockState old,BlockState planned) {
        if (old==planned || !CampaignRailBlocks.track(planned) || !old.getFluidState().isEmpty()) return old;
        if (old.isAir() || old.is(Blocks.SNOW)) return planned;
        // Never rotate a foreign track into the line. A planned crossing may add
        // its second axis to a compatible first axis on the original ballast.
        if (!CampaignRailBlocks.track(old) || (CampaignRailBlocks.axes(old)&CampaignRailBlocks.axes(planned))==0) return old;
        return CampaignRailBlocks.merge(old,planned);
    }

    static boolean raisedBallast(BlockState top,BlockState base,BlockState above) {
        return top.is(Blocks.GRAVEL) && base.is(Blocks.STONE_BRICKS) && above.isAir();
    }

    private static int lay(ServerLevel level,LevelChunk chunk,TrunkRailChunk part,int quota,long deadline) {
        Integer saved=installed.getIfPresent(chunk);
        if (saved!=null) {
            part.resume(saved);
            // Never re-cut reinstated ballast on an already completed layout.
            if(saved==part.columns() || saved<0) part.cleared=part.cuts.size();
        }
        // Recess only generated ballast. A centre chunk without endpoints
        // must also finish this pass before either end publishes the curve.
        int used=0;
        while(part.cleared<part.cuts.size() && used<quota && System.nanoTime()<deadline) {
            var cut=part.cuts.get(part.cleared);
            boolean deep=part.deep.contains(cut);
            if(deep && quota-used<2) break;
            part.cleared++;
            used+=deep ? 2 : 1;
            if(!raisedBallast(chunk.getBlockState(cut),chunk.getBlockState(cut.below()),chunk.getBlockState(cut.above()))
                    || protectedAt(level,cut) || chunk.getBlockEntityNbt(cut)!=null) continue;
            var bed=part.slabs.contains(cut) ? Blocks.ANDESITE_SLAB : Blocks.AIR;
            // Two rounded grades can overlap at a fork. Touch only the
            // verified brick course immediately beneath the generated gravel.
            if(deep) {
                if(protectedAt(level,cut.below()) || chunk.getBlockEntityNbt(cut.below())!=null
                        || !level.setBlock(cut,Blocks.AIR.defaultBlockState(),CampaignCityWork.FLAGS)) continue;
                part.changed=true;
                cut=cut.below();
            }
            if(level.setBlock(cut,bed.defaultBlockState(),CampaignCityWork.FLAGS)) {
                part.changed=true;
                part.litAt=level.getGameTime()+2;
            }
        }
        if(part.cleared<part.cuts.size()) return used;
        int start=part.cursor;
        while(part.cursor<part.tracks.size() && part.cursor-start+used<quota && System.nanoTime()<deadline) {
            int[] t=part.tracks.get(part.cursor++);
            var pos=new BlockPos(t[0],t[1],t[2]);
            if (!ballast(chunk.getBlockState(pos.below())) || protectedAt(level,pos)) continue;
            BlockState old=chunk.getBlockState(pos);
            BlockState next=replacement(old,track(t[5],t[4]==1));
            if (old==next || !old.hasBlockEntity() && chunk.getBlockEntityNbt(pos)!=null) continue;
            // Neither onPlace nor onRemove suppresses Create's lateral support
            // reads for UPDATE_KNOWN_SHAPE. Retry this exact column once resident.
            if (!supported(level,part,pos,next,null)) { part.cursor--; break; }
            if (level.setBlock(pos,next,CampaignCityWork.FLAGS)) {
                level.scheduleTick(pos,next.getBlock(),1);
                part.changed=true;
            }
        }
        part.placed=part.cursor>=part.tracks.size();
        if (start!=part.cursor || part.placed && used>0) {
            int completed=part.cuts.isEmpty() ? -1 : part.columns();
            installed.put(chunk,part.placed ? completed : part.cursor);
            chunk.setUnsaved(true);
        }
        if (part.placed && part.changed) changed(level,part.key);
        return used+part.cursor-start;
    }

    private static boolean endpoint(ServerLevel level,BlockPos pos,double x,double z) {
        if (protectedAt(level,pos)) return false;
        BlockState state=level.getBlockState(pos);
        int axis=Math.abs(x)<1e-6 ? 2 : Math.abs(z)<1e-6 ? 1 : x*z>0 ? 4 : 8;
        // Removing the last connection can reset turn. The curve writer restores
        // it only after both real tracks are present, never over a removed track.
        return state.getBlock()==track(1,true).getBlock()
                && (CampaignRailBlocks.axes(state)&axis)!=0 && ballast(level.getBlockState(pos.below()));
    }

    private static boolean join(ServerLevel level,TrunkRailChunk part,long now) {
        for (var link : part.curves) {
            if (link.done || link.retry>now) continue;
            long peer=link.other(part.key);
            if (!index.chunks.get(peer).placed || peer!=part.key && resident(level,peer)==null) continue;
            long bed=link.pendingBed(index,now);
            if (bed!=Long.MIN_VALUE) {
                part.await(bed,link);
                enqueue(level,bed,true);
                return false;
            }
            if (link.retry>now) continue;
            var c=link.curve;
            var a=BlockPos.containing(c[0],c[1],c[2]);
            var b=BlockPos.containing(c[3],c[4],c[5]);
            if (!endpoint(level,a,c[12],c[13]) || !endpoint(level,b,c[14],c[15])) {
                link.done=true; // protected, occupied or deliberately removed
            } else if (!canBind(level,a,link.first,link) || !canBind(level,b,link.last,link)) {
                continue;
            } else if (CampaignRailBlocks.curve(level,c)) {
                link.done=true;
                changed(level,part.key);
                if (peer!=part.key) changed(level,peer);
            } else {
                if (++link.attempts==3)
                    RadarAddonMod.LOGGER.warn("V9 rail endpoints not ready at {} and {}, retrying on demand",a,b);
                link.retry=now+Math.min(200,5L*link.attempts);
            }
            return true;
        }
        return false;
    }

    private static boolean canBind(ServerLevel level,BlockPos pos,long key,TrunkRailLink link) {
        var state=level.getBlockState(pos);
        if (state.hasBlockEntity()) return true;
        var part=index.chunks.get(key);
        if (supported(level,part,pos,state,link)) return true;
        enqueue(level,key,false);
        return false;
    }

    private static void changed(ServerLevel level,long key) {
        int x=ChunkPos.getX(key),z=ChunkPos.getZ(key);
        CampaignFarPreparation.changed(level,x,z);
        CampaignLoadedRoads.changed(level,x,z);
    }

    private static void reset() {
        if (pending!=null) pending.cancel(false);
        pending=null;
        index=null;
        source=null;
        owner=null;
        Arrays.fill(states,null);
        work.clear();
        installed.invalidateAll();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { if (event.getLevel()==owner) reset(); }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { reset(); }
}
