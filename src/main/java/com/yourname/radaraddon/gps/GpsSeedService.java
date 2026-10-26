package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Server-owned seed preview: bounded detached work and a small cache shared by requesting players. */
@Mod.EventBusSubscriber(modid="radaraddon",bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class GpsSeedService {
    private static final ArrayBlockingQueue<GpsSeedWork> JOBS=new ArrayBlockingQueue<>(GpsMapRules.MAX_PENDING);
    private static final ArrayBlockingQueue<GpsSeedResult> RESULTS=new ArrayBlockingQueue<>(GpsMapRules.MAX_PENDING);
    private static final Map<ServerLevel,GpsSeedDimension> DIMENSIONS=new IdentityHashMap<>();
    private static final Map<GpsSeedKey,GpsSeedPending> PENDING=new HashMap<>();
    private static final Map<UUID,GpsSeedPlayer> PLAYERS=new HashMap<>();
    private static final LinkedHashMap<GpsSeedKey,GpsSeedResult> CACHE=new LinkedHashMap<>(128,.75f,true);
    private static long generation;private static Thread worker;
    private GpsSeedService(){}

    public static void request(ServerPlayer player,GpsMapRequestPacket request){
        ServerLevel level=player.serverLevel();
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level)||!player.isAlive()||player.isRemoved())return;
        long tick=level.getServer().getTickCount();UUID id=player.getUUID();
        GpsSeedPlayer owner=PLAYERS.get(id);
        if(owner==null||owner.session!=request.session()){
            GpsSeedPlayer previous=owner;cancelPlayer(id);owner=new GpsSeedPlayer(request.session(),tick);
            if(previous!=null){owner.credits=previous.credits;owner.lastTick=previous.lastTick;}
            PLAYERS.put(id,owner);
        }
        if(!owner.take(tick)){reply(player,request,GpsMapRules.BUSY,null);return;}
        if(!GpsMapRules.inRange(player.getX(),player.getZ(),request.x(),request.z(),request.step())){reply(player,request,GpsMapRules.OUTSIDE,null);return;}
        GpsSeedDimension dim=dimension(level);
        if(dim.epoch.blueprint==null){reply(player,request,GpsMapRules.UNSUPPORTED,null);return;}
        if(dim.failed){reply(player,request,GpsMapRules.FAILED,null);return;}
        GpsSeedKey key=new GpsSeedKey(dim.epoch.id,request.key());GpsSeedResult cached=CACHE.get(key);
        if(cached!=null){reply(player,request,cached.status(),cached);return;}
        int outstanding=0;for(GpsSeedPending pending:PENDING.values())for(GpsSeedWaiter waiter:pending.waiters)if(waiter.player().equals(id))outstanding++;
        if(outstanding>=GpsMapRules.MAX_CLIENT_PENDING){reply(player,request,GpsMapRules.BUSY,null);return;}
        GpsSeedWaiter waiter=new GpsSeedWaiter(id,request.session());GpsSeedPending same=PENDING.get(key);
        if(same!=null){
            if(same.waiters.contains(waiter))return;
            if(same.waiters.size()>=8){reply(player,request,GpsMapRules.BUSY,null);return;}
            same.waiters.add(waiter);return;
        }
        if(PENDING.size()>=GpsMapRules.MAX_PENDING){reply(player,request,GpsMapRules.BUSY,null);return;}
        ensureWorker();GpsSeedWork work=new GpsSeedWork(key,dim.epoch,new AtomicBoolean(true));GpsSeedPending pending=new GpsSeedPending(work);pending.waiters.add(waiter);
        PENDING.put(key,pending);
        if(!JOBS.offer(work)){PENDING.remove(key);reply(player,request,GpsMapRules.BUSY,null);}
    }
    private static GpsSeedDimension dimension(ServerLevel level){
        Object generator=level.getChunkSource().getGenerator(),random=level.getChunkSource().randomState();GpsSeedDimension dim=DIMENSIONS.get(level);
        if(dim!=null&&dim.generator==generator&&dim.random==random)return dim;
        if(dim!=null)invalidate(dim);
        GpsSeedBlueprint capture=null;
        try{capture=GpsSeedCapture.capture(level);}catch(RuntimeException|LinkageError failure){RadarAddonMod.LOGGER.warn("[GpsMap] Generator preview unavailable for {} ({})",level.dimension().location(),failure.getClass().getSimpleName());}
        dim=new GpsSeedDimension(generator,random,new GpsSeedEpoch(++generation,capture));DIMENSIONS.put(level,dim);return dim;
    }
    private static void ensureWorker(){
        if(worker!=null&&worker.isAlive())return;
        worker=new Thread(new GpsSeedWorker(JOBS,RESULTS),"radaraddon-gps-seed");worker.setDaemon(true);worker.setPriority(Thread.MIN_PRIORITY);worker.start();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        for(int n=0;n<8;n++){
            GpsSeedResult result=RESULTS.poll();if(result==null)break;
            GpsSeedPending pending=PENDING.get(result.key());
            // A cancelled job can finish after a replacement for the same grid has been queued.
            if(pending==null||pending.work!=result.work()||!pending.work.epoch().active)continue;
            PENDING.remove(result.key());
            if(result.status()==GpsMapRules.OK){CACHE.put(result.key(),result);while(CACHE.size()>128)CACHE.remove(CACHE.keySet().iterator().next());}
            else{
                for(GpsSeedDimension dim:DIMENSIONS.values())if(dim.epoch.id==result.key().epoch()&&!dim.failed){dim.failed=true;RadarAddonMod.LOGGER.warn("[GpsMap] Seed preview failed ({}); disabled for this dimension session, observed maps remain available",result.failure());}
            }
            for(GpsSeedWaiter waiter:pending.waiters){
                ServerPlayer player=event.getServer().getPlayerList().getPlayer(waiter.player());GpsSeedPlayer owner=PLAYERS.get(waiter.player());
                if(player==null||owner==null||owner.session!=waiter.session())continue;
                GpsSeedDimension current=dimension(player.serverLevel());if(current.epoch.id!=result.key().epoch())continue;
                GpsMapTileKey tile=result.key().tile();
                reply(player,new GpsMapRequestPacket(waiter.session(),tile.x(),tile.z(),tile.step()),result.status(),result);
            }
        }
    }
    private static void reply(ServerPlayer player,GpsMapRequestPacket request,byte status,GpsSeedResult result){
        GpsMapNetwork.send(player,new GpsMapResponsePacket(request.session(),player.level().dimension().location().toString(),request.x(),request.z(),request.step(),status,
                result!=null&&status==GpsMapRules.OK?result.colors():new int[0],result!=null&&status==GpsMapRules.OK?result.heights():new short[0]));
    }
    private static void invalidate(GpsSeedDimension dim){
        dim.epoch.active=false;
        PENDING.entrySet().removeIf(e->{if(e.getKey().epoch()!=dim.epoch.id)return false;e.getValue().work.active().set(false);return true;});
        JOBS.removeIf(w->w.key().epoch()==dim.epoch.id);RESULTS.removeIf(r->r.key().epoch()==dim.epoch.id);CACHE.keySet().removeIf(k->k.epoch()==dim.epoch.id);
    }
    private static void cancelPlayer(UUID player){
        PLAYERS.remove(player);
        PENDING.entrySet().removeIf(e->{e.getValue().waiters.removeIf(w->w.player().equals(player));if(!e.getValue().waiters.isEmpty())return false;e.getValue().work.active().set(false);return true;});
        JOBS.removeIf(w->!w.active().get());
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event){cancelPlayer(event.getEntity().getUUID());}
    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event){cancelPlayer(event.getEntity().getUUID());}
    @SubscribeEvent public static void unload(LevelEvent.Unload event){if(event.getLevel() instanceof ServerLevel level){GpsSeedDimension dim=DIMENSIONS.remove(level);if(dim!=null)invalidate(dim);}}
    @SubscribeEvent public static void stop(ServerStoppedEvent event){
        for(GpsSeedDimension dim:DIMENSIONS.values())invalidate(dim);DIMENSIONS.clear();PLAYERS.clear();PENDING.clear();CACHE.clear();JOBS.clear();RESULTS.clear();
        if(worker!=null)worker.interrupt();worker=null;
    }
}
