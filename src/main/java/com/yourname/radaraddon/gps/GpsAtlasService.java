package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Server-wide observation service. Requests only read the atlas; exploration independently samples loaded chunks. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class GpsAtlasService{
    private static final GpsTileStore IO=new GpsTileStore();
    private static final Map<UUID,GpsAtlasPlayer> PLAYERS=new HashMap<>();
    private static final ArrayDeque<GpsAtlasPending> PENDING=new ArrayDeque<>();
    private static final LinkedHashMap<GpsAtlasChunkKey,GpsAtlasChunk> CHUNKS=new LinkedHashMap<>(256,.75f,true);
    private static MinecraftServer owner;private static GpsAtlasCache cache;private static int nextPlayer;private static long lastSampleWarning;
    private GpsAtlasService(){}
    private static void ensure(MinecraftServer server){
        if(owner==server)return;
        if(cache!=null)finish();owner=server;cache=new GpsAtlasCache(server.getWorldPath(LevelResource.ROOT).resolve("radaraddon/gps"),IO);
    }
    public static void request(ServerPlayer player,GpsAtlasRequestPacket request){
        ServerLevel level=player.serverLevel();if(!VS2ReflectionHelper.isLiveMinecraftLevel(level)||player.isRemoved()||!GpsMapRules.dimension(level.dimension().location().toString()))return;
        ensure(level.getServer());long now=owner.getTickCount();GpsAtlasPlayer state=PLAYERS.computeIfAbsent(player.getUUID(),k->new GpsAtlasPlayer(now));
        if(!state.take(now)){send(player,request,GpsMapRules.BUSY);return;}
        if(!GpsAtlasRules.inRange(player.getX(),player.getZ(),request.x(),request.z(),request.step())){send(player,request,GpsMapRules.OUTSIDE);return;}
        int own=0;for(GpsAtlasPending p:PENDING)if(p.player()==player)own++;
        if(own>=4||PENDING.size()>=GpsAtlasRules.MAX_PENDING){send(player,request,GpsMapRules.BUSY);return;}
        PENDING.addLast(new GpsAtlasPending(player,level,request,now));
    }
    private static void send(ServerPlayer p,GpsAtlasRequestPacket r,byte status){GpsMapNetwork.send(p,GpsAtlasCache.empty(p.level().dimension().location().toString(),r,status,0));}
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;MinecraftServer server=event.getServer();ensure(server);
        cache.pollLoads(2);
        int pending=PENDING.size(),replies=0;long now=server.getTickCount();
        for(int n=0;n<pending&&replies<8;n++){
            GpsAtlasPending p=PENDING.removeFirst();ServerPlayer player=server.getPlayerList().getPlayer(p.player().getUUID());
            if(player!=p.player()||player.isRemoved()||player.serverLevel()!=p.level())continue;
            if(now-p.tick()>200){send(player,p.request(),GpsMapRules.BUSY);replies++;continue;}
            GpsAtlasResponsePacket result=cache.response(p.level().dimension().location().toString(),p.request());
            if(result==null)PENDING.addLast(p);else{GpsMapNetwork.send(player,result);replies++;}
        }
        sample(server,now,System.nanoTime()+1_000_000L);
        // Snapshot copying is bounded separately from the 1ms terrain observation budget.
        if((now&15)==0)cache.flush(2);
    }
    private static void sample(MinecraftServer server,long now,long deadline){
        List<ServerPlayer> players=server.getPlayerList().getPlayers();if(players.isEmpty())return;
        int columns=0,turns=0,maxTurns=Math.min(64,players.size()*8);
        while(columns<64&&turns++<maxTurns&&System.nanoTime()<deadline){
            ServerPlayer p=players.get(Math.floorMod(nextPlayer++,players.size()));ServerLevel level=p.serverLevel();
            if(!VS2ReflectionHelper.isLiveMinecraftLevel(level)||p.isRemoved()||!p.isAlive())continue;
            String dim=level.dimension().location().toString();if(!GpsMapRules.dimension(dim)||!Double.isFinite(p.getX())||!Double.isFinite(p.getZ())||Math.abs(p.getX())>29_999_000||Math.abs(p.getZ())>29_999_000)continue;
            GpsAtlasPlayer state=PLAYERS.computeIfAbsent(p.getUUID(),k->new GpsAtlasPlayer(now));int centerX=(int)Math.floor(p.getX())>>4,centerZ=(int)Math.floor(p.getZ())>>4;
            if(state.cx!=centerX||state.cz!=centerZ){state.cx=centerX;state.cz=centerZ;state.scanIndex=0;}
            int radius=Math.max(2,Math.min(32,server.getPlayerList().getViewDistance())),side=radius*2+1,total=side*side;
            for(int attempt=0;attempt<8&&System.nanoTime()<deadline;attempt++){
                int index=Math.floorMod(state.scanIndex,total);int[] offset=offset(index);
                int cx=centerX+offset[0],cz=centerZ+offset[1];var loaded=level.getChunkSource().getChunkNow(cx,cz);
                if(loaded==null){state.scanIndex=(state.scanIndex+1)%total;continue;}
                GpsAtlasChunkKey key=new GpsAtlasChunkKey(dim,cx,cz);GpsAtlasChunk work=CHUNKS.computeIfAbsent(key,k->new GpsAtlasChunk());
                while(CHUNKS.size()>4096)CHUNKS.remove(CHUNKS.keySet().iterator().next());
                if(work.completedAt!=Long.MIN_VALUE&&now-work.completedAt<1200){state.scanIndex=(state.scanIndex+1)%total;continue;}
                boolean blocked=false;
                for(int n=0;n<8&&columns<64&&work.column<256&&System.nanoTime()<deadline;n++){
                    try{
                        columns++;
                        GpsMapSample value=GpsObservedSampler.sample(level,loaded,work.column);
                        if(!cache.observe(dim,value.wx(),value.wz(),value.argb(),value.y())){blocked=true;break;}
                        work.column++;
                    }catch(RuntimeException failure){
                        if(now-lastSampleWarning>=1200){lastSampleWarning=now;RadarAddonMod.LOGGER.warn("[GpsAtlas] Surface sampling unavailable at loaded chunk {} {}: {}",cx,cz,failure.getClass().getSimpleName());}
                        state.scanIndex=(state.scanIndex+1)%total;blocked=true;break;
                    }
                }
                if(work.column>=256){work.column=0;work.completedAt=now;state.scanIndex=(state.scanIndex+1)%total;}
                if(blocked||work.column>0)break;
            }
        }
    }
    /** Square spiral with center first; independent of server load order and negative world coordinates. */
    static int[] offset(int index){
        if(index==0)return new int[]{0,0};int ring=(int)Math.ceil((Math.sqrt(index+1)-1)/2),side=ring*2,start=(2*ring-1)*(2*ring-1),n=index-start;
        if(n<side)return new int[]{ring,-ring+n};n-=side;if(n<side)return new int[]{ring-n,ring};n-=side;if(n<side)return new int[]{-ring,ring-n};n-=side;return new int[]{-ring+n,-ring};
    }
    private static void remove(UUID id){PLAYERS.remove(id);PENDING.removeIf(p->p.player().getUUID().equals(id));}
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){remove(e.getEntity().getUUID());}
    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent e){remove(e.getEntity().getUUID());}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel level){PENDING.removeIf(p->p.level()==level);String dim=level.dimension().location().toString();CHUNKS.keySet().removeIf(k->k.dimension().equals(dim));}}
    private static void finish(){
        boolean accepted=cache==null||cache.flushAll();boolean durable=IO.awaitWrites(2000);
        if(!accepted||!durable)RadarAddonMod.LOGGER.warn("[GpsAtlas] Shutdown map persistence still pending (accepted={}, {}); retaining queued snapshots for retry",accepted,IO.status());
        IO.beginSession(null);PLAYERS.clear();PENDING.clear();CHUNKS.clear();cache=null;owner=null;nextPlayer=0;
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event){finish();}
}
