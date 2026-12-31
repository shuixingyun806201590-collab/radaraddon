package com.yourname.radaraddon.server;

import com.yourname.radaraddon.campaign.RegionOrders;
import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.eo.EoStations;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

@Mod.EventBusSubscriber(modid="radaraddon")
public final class SoldierLodServer {
    private SoldierLodServer(){}
    private static final Map<ServerLevel,Set<SoldierMob>> units=new IdentityHashMap<>();
    private static final Map<ServerPlayer,Set<SoldierMob>> tracked=new WeakHashMap<>();
    private static final Set<ServerPlayer> sent=Collections.newSetFromMap(new WeakHashMap<>());

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void join(EntityJoinLevelEvent e){
        if(e.getLevel() instanceof ServerLevel l && e.getEntity() instanceof SoldierMob s)
            units.computeIfAbsent(l,k->new HashSet<>()).add(s);
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){
        if(e.getLevel() instanceof ServerLevel l && e.getEntity() instanceof SoldierMob s){
            var all=units.get(l);
            if(all!=null)all.remove(s);
            for(var group:tracked.values())group.remove(s);
        }
    }
    @SubscribeEvent public static void start(PlayerEvent.StartTracking e){
        if(e.getEntity() instanceof ServerPlayer p && e.getTarget() instanceof SoldierMob s)
            tracked.computeIfAbsent(p,k->new HashSet<>()).add(s);
    }
    @SubscribeEvent public static void stop(PlayerEvent.StopTracking e){
        if(e.getEntity() instanceof ServerPlayer p && e.getTarget() instanceof SoldierMob s){
            var group=tracked.get(p);
            if(group!=null)group.remove(s);
        }
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){
        tracked.remove(e.getEntity());sent.remove(e.getEntity());
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){
        if(e.getLevel() instanceof ServerLevel l){
            units.remove(l);
            tracked.values().forEach(group->group.removeIf(s->s.level()==l));
            sent.removeIf(p->p.level()==l);
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        for(var p:e.getServer().getPlayerList().getPlayers())
            if(Math.floorMod(e.getServer().getTickCount()+p.getId(),SoldierSnapshot.INTERVAL)==0
                    && VesselChannel.connected(p))sync(p);
    }

    private static void sync(ServerPlayer p){
        var l=p.serverLevel();
        var all=units.get(l);
        var net=p.connection.connection;
        if(!net.isMemoryConnection() && !SoldierLodChannel.CHANNEL.isRemotePresent(net))return;
        var eye=VsPhysics.viewerPosition(p);
        if(eye==null)return;
        long craft=VsPhysics.shipId(VsPhysics.seatedShip(p));
        int radius=craft>0 && EoStations.viewing(p,craft)?SoldierSnapshot.OPTICAL_RANGE:SoldierSnapshot.RANGE;
        var batch=new SoldierLodBatch(eye,radius);
        var real=tracked.getOrDefault(p,Set.of());
        if(all!=null)for(var s:all){
            if(!s.isAlive() || s.isRemoved() || !s.isAddedToWorld() || s.isInvisibleTo(p))continue;
            batch.live(s.getId(),s.getX(),s.getY(),s.getZ(),s.yBodyRot,s.kind(),s.side(),s.outfit(),s.pose(),
                    s.firedSince(l.getGameTime()-SoldierSnapshot.INTERVAL+1),real.contains(s));
        }
        RegionOrders.remoteGroups(l).visibleRows(row->batch.remote(l,row));
        if(batch.isEmpty()){if(!sent.remove(p))return;}else sent.add(p);
        SoldierLodChannel.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),batch.snapshot(l.dimension().location()));
    }
}
