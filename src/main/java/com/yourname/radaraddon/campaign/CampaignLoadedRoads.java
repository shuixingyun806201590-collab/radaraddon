package com.yourname.radaraddon.campaign;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dh.DhPoiServer;
import com.yourname.radaraddon.dhground.DhGroundObjectServer;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.worldgen.continent.ContinentTrunkNet;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;
import com.yourname.radaraddon.worldgen.continent.TrunkSurface;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkDataEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.ChunkWatchEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * V9 trunks are native worldgen. Their imported campaign edges already count
 * as built, so the campaign builder must never replay them. Check a missing
 * natural pavement once, then republish the actual resident chunk, including
 * later damage. Campaign spurs and old roads keep their journal and builder.
 */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class CampaignLoadedRoads {
    private CampaignLoadedRoads() {}
    static final String MARKER="radaraddonRoadSurface1";
    // Chunk NBT callbacks can run off-thread. Weak identity carries the bit
    // through unload until serialization, without retaining any chunk.
    private static final Cache<LevelChunk,Boolean> surveyed=CacheBuilder.newBuilder()
            .weakKeys().maximumSize(65536).build();
    private static final LoadedRoadQueue queue=new LoadedRoadQueue();
    private static ServerLevel owner;
    private static long checked,placed,refreshes;

    public static String status() {
        return "loaded-roads pending="+queue.size()+" checked="+checked+" placed="+placed
                +" refreshes="+refreshes+" dropped="+queue.dropped;
    }

    private static LevelChunk full(ChunkAccess chunk) {
        if(chunk instanceof ImposterProtoChunk wrapped)return wrapped.getWrapped();
        return chunk instanceof LevelChunk levelChunk?levelChunk:null;
    }

    @SubscribeEvent public static void read(ChunkDataEvent.Load event) {
        if(!event.getData().getBoolean(MARKER))return;
        LevelChunk chunk=full(event.getChunk());
        if(chunk!=null)surveyed.put(chunk,Boolean.TRUE);
    }

    @SubscribeEvent public static void write(ChunkDataEvent.Save event) {
        LevelChunk chunk=full(event.getChunk());
        if(chunk!=null && surveyed.getIfPresent(chunk)!=null)event.getData().putBoolean(MARKER,true);
    }

    private static boolean live(ServerLevel level) {
        return VS2ReflectionHelper.isLiveMinecraftLevel(level) && level.dimension()==Level.OVERWORLD
                && level.getServer().isSameThread();
    }

    private static void offer(ServerLevel level,long key,boolean edit) {
        if(!live(level))return;
        if(owner!=level){
            queue.clear();
            owner=level;
        }
        queue.offer(key,level.getGameTime(),edit);
    }

    @SubscribeEvent public static void load(ChunkEvent.Load event) {
        // Forge posts this before FULL status. Never inspect any blocks here.
        if(event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk)
            offer(level,event.getChunk().getPos().toLong(),false);
    }

    @SubscribeEvent public static void watch(ChunkWatchEvent.Watch event) {
        offer(event.getLevel(),event.getPos().toLong(),false);
    }

    @SubscribeEvent public static void leave(ChunkEvent.Unload event) {
        if(event.getLevel()==owner && owner!=null && live(owner)){
            ChunkPos pos=event.getChunk().getPos();
            queue.unload(pos.toLong());
            DhPoiServer.roadUnloaded(owner,pos.x,pos.z);
        }
    }

    private static void playerEdit(ServerLevel level,BlockPos p){
        int x=p.getX()>>4,z=p.getZ()>>4;
        if(!live(level))return;
        if(CampaignTrunkRoads.net().reserved(p.getX(),p.getZ(),0)){
            // A build or a blast before the first check also owns the terrain.
            // Do not pave over a player's freshly placed dirt or stone.
            LevelChunk chunk=level.getChunkSource().getChunkNow(x,z);
            if(chunk!=null && surveyed.getIfPresent(chunk)==null){
                surveyed.put(chunk,Boolean.TRUE);
                chunk.setUnsaved(true);
            }
        }else if(!CampaignRoads.builtChunk(x,z))return;
        changed(level,x,z);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void place(BlockEvent.EntityPlaceEvent e){
        if(e.getLevel() instanceof ServerLevel level)playerEdit(level,e.getPos());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void destroy(BlockEvent.BreakEvent e){
        if(e.getLevel() instanceof ServerLevel level)playerEdit(level,e.getPos());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(ExplosionEvent.Detonate e){
        if(!(e.getLevel() instanceof ServerLevel level)||!live(level))return;
        int n=Math.min(512,e.getAffectedBlocks().size());
        for(int i=0;i<n;i++)playerEdit(level,e.getAffectedBlocks().get(i));
    }

    static void changed(ServerLevel level,int cx,int cz) {
        offer(level,ChunkPos.asLong(cx,cz),true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void tick(TickEvent.LevelTickEvent event) {
        if(event.phase!=TickEvent.Phase.END || event.level!=owner || owner==null || queue.size()==0 || !live(owner))return;
        ServerLevel level=owner;
        long now=level.getGameTime();
        double ms=level.getServer().getAverageTickTime();
        boolean busy=!Double.isFinite(ms)||ms>35;
        if(busy && (now&3)!=0)return;
        long deadline=System.nanoTime()+(busy?100_000L:450_000L);
        int slices=Math.min(queue.size(),busy?2:16);
        long edits=placed;
        for(int i=0;i<slices;i++) {
            LoadedRoadTask task=queue.rotate();
            if(task==null)break;
            service(level,task,now,deadline,busy?4:24,edits);
            if(placed-edits>=(busy?4:24)||System.nanoTime()>=deadline)break;
        }
    }

    private static void service(ServerLevel level,LoadedRoadTask task,long now,long deadline,int quota,long edits) {
        int cx=ChunkPos.getX(task.key),cz=ChunkPos.getZ(task.key);
        var net=CampaignTrunkRoads.net();
        boolean trunk=net.reserved((cx<<4)+8,(cz<<4)+8,12);
        if(!trunk && !task.edited && !CampaignRoads.builtChunk(cx,cz)){
            if(!CampaignRoads.awaitingRoadIndex() || now-task.enqueued>200)queue.finish(task.key,now,false);
            return;
        }
        LevelChunk chunk=level.getChunkSource().getChunkNow(cx,cz);
        if(chunk==null || chunk.isEmpty()){
            if(now-task.enqueued>40)queue.finish(task.key,now,false);
            return;
        }
        if(!CampaignConstruction.valid(level,cx,cz)){
            queue.finish(task.key,now,false);
            return;
        }
        if(!task.complete) {
            if(trunk && surveyed.getIfPresent(chunk)==null) {
                int end=Math.min(256,task.cursor+64);
                BlockPos.MutableBlockPos p=new BlockPos.MutableBlockPos();
                do {
                    int i=task.cursor++;
                    int x=(cx<<4)+(i&15),z=(cz<<4)+(i>>4);
                    var r=net.nearest(x,z,10,false);
                    var rail=net.nearest(x,z,10,true);
                    boolean road=inside(r,x,z),track=inside(rail,x,z);
                    if(road||track){
                        task.road=true;
                        // Bridge kits, crossings and other structures are not
                        // reconstructible from a ground profile.
                        if(road!=track && patch(level,chunk,p,track?rail:r,x,z)){
                            placed++;
                            task.edited=true;
                        }
                    }
                }while(task.cursor<end && placed-edits<quota && System.nanoTime()<deadline);
                if(task.cursor<256)return;
                checked++;
                if(task.road){
                    surveyed.put(chunk,Boolean.TRUE);
                    chunk.setUnsaved(true);
                }
            } else task.road=trunk;
            task.complete=true;
            if(!task.road && !task.edited && !CampaignRoads.builtChunk(cx,cz)){
                queue.finish(task.key,now,false);
                return;
            }
            DhGroundObjectServer.changed(level,cx,cz);
        }
        if(DhPoiServer.loadedRoad(level,cx,cz,task.edited)){
            refreshes++;
            queue.finish(task.key,now,true);
        }else if(now-task.enqueued>1200)queue.finish(task.key,now,false);
    }

    static boolean inside(TrunkSegment s,int x,int z) {
        return s!=null && s.distance2(x,z)<(s.extent()+.5)*(s.extent()+.5);
    }

    private static boolean natural(BlockState state) {
        if(state.hasBlockEntity() || !state.getFluidState().isEmpty())return false;
        Block b=state.getBlock();
        return b==Blocks.GRASS_BLOCK || b==Blocks.DIRT || b==Blocks.COARSE_DIRT || b==Blocks.ROOTED_DIRT
                || b==Blocks.STONE || b==Blocks.ANDESITE || b==Blocks.GRANITE || b==Blocks.DIORITE
                || b==Blocks.GRAVEL || b==Blocks.SAND || b==Blocks.RED_SAND || b==Blocks.PODZOL
                || b==Blocks.SNOW_BLOCK || b==Blocks.MYCELIUM || b==Blocks.MUD;
    }

    static int lateral(TrunkSegment s,int x,int z) {
        double dx=s.x1()-s.x0(),dz=s.z1()-s.z0();
        return Math.abs((int)Math.round(((z-s.z0())*dx-(x-s.x0())*dz)/Math.hypot(dx,dz)));
    }

    static int station(TrunkSegment s,int x,int z) {
        return (int)Math.round(Math.hypot(s.x1()-s.x0(),s.z1()-s.z0())*s.projection(x,z));
    }

    static Block candidate(ChunkAccess chunk,BlockPos.MutableBlockPos p,TrunkSegment s,int x,int z){
        if(!inside(s,x,z)||s.span()!=null || chunk.getPos().x!=x>>4 || chunk.getPos().z!=z>>4)return null;
        int y=s.height(x,z),side=lateral(s,x,z);
        if(side>s.half() || y<=chunk.getMinBuildHeight() || y+1>=chunk.getMaxBuildHeight())return null;
        Block want=TrunkSurface.surface(chunk,s,x,z,side,station(s,x,z),false);
        BlockState cur=chunk.getBlockState(p.set(x,y,z));
        if(cur.is(want) || !natural(cur))return null;
        // Never fill air/craters or clear a building above the alignment.
        if(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)!=y
                || chunk.getBlockEntityNbt(p)!=null)return null;
        BlockState above=chunk.getBlockState(p.set(x,y+1,z));
        BlockState below=chunk.getBlockState(p.set(x,y-1,z));
        if(!above.isAir() && !above.is(Blocks.SNOW))return null;
        // Sand and red sand often sit directly on these strata. Never widen the replaceable top list.
        boolean sediment=s.rural() && (below.is(Blocks.SANDSTONE) || below.is(Blocks.RED_SANDSTONE)
                || below.is(Blocks.TERRACOTTA) || below.is(net.minecraft.tags.BlockTags.TERRACOTTA));
        if(!natural(below) && !sediment && !(s.rail() && below.is(Blocks.STONE_BRICKS)))return null;
        p.set(x,y,z);
        return want;
    }

    private static boolean patch(ServerLevel level,LevelChunk chunk,BlockPos.MutableBlockPos p,TrunkSegment s,int x,int z){
        Block want=candidate(chunk,p,s,x,z);
        if(want==null || !level.getWorldBorder().isWithinBounds(p) || chunk.getBlockEntities().containsKey(p))return false;
        if(CampaignProtection.locked(level,p)||CampaignVillages.owns(level,p)
                || CampaignRoadGround.inBuiltTown(level,p))return false;
        return level.setBlock(p.immutable(), want.defaultBlockState(), CampaignRoadBuilder.FLAGS);
    }

    private static void reset(){
        owner=null;
        queue.clear();
        surveyed.invalidateAll();
        checked=placed=refreshes=0;
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel()==owner)reset();}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){reset();}
}
