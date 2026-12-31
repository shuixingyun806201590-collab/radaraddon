package com.yourname.radaraddon.server;

import com.yourname.radaraddon.campaign.soldier.*;
import com.yourname.radaraddon.eo.EoStations;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.*;
import net.minecraft.core.BlockPos;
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

    static boolean include(double d2,double horizontal,int radius,boolean real,int boundary){
        return d2>=64*64 && d2<=radius*radius && (!real || horizontal>=boundary-16);
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END || units.isEmpty() && sent.isEmpty())return;
        for(var p:e.getServer().getPlayerList().getPlayers())
            if(Math.floorMod(e.getServer().getTickCount()+p.getId(),SoldierSnapshot.INTERVAL)==0
                    && VesselChannel.connected(p))sync(p);
    }

    private static void sync(ServerPlayer p){
        var l=p.serverLevel();
        var all=units.get(l);
        if((all==null || all.isEmpty()) && !sent.contains(p))return;
        var net=p.connection.connection;
        if(!net.isMemoryConnection() && !SoldierLodChannel.CHANNEL.isRemotePresent(net))return;
        var eye=VsPhysics.viewerPosition(p);
        if(eye==null)return;
        var origin=BlockPos.containing(eye);
        var real=tracked.getOrDefault(p,Set.of());
        int boundary=Math.min(l.getServer().getPlayerList().getViewDistance()*16,
                l.getServer().getScaledTrackingDistance(SoldierLod.TRACKING_CHUNKS*16));
        long craft=VsPhysics.shipId(VsPhysics.seatedShip(p));
        int radius=craft>0 && EoStations.viewing(p,craft)?640:512;
        Comparator<SoldierMob> order=Comparator.<SoldierMob>comparingDouble(s->s.distanceToSqr(eye))
                .thenComparingInt(SoldierMob::getId);
        var nearest=new PriorityQueue<>(order.reversed());
        if(all!=null)for(var s:all){
            if(!s.isAlive() || s.isRemoved() || !s.isAddedToWorld() || s.isInvisibleTo(p))continue;
            double d2=s.distanceToSqr(eye),edge=Math.max(Math.abs(eye.x-s.getX()),Math.abs(eye.z-s.getZ()));
            if(!include(d2,edge,radius,real.contains(s),boundary))continue;
            if(nearest.size()==SoldierSnapshot.LIMIT){
                if(order.compare(s,nearest.peek())>=0)continue;
                nearest.poll();
            }
            nearest.add(s);
        }
        if(nearest.isEmpty()){if(!sent.remove(p))return;}else sent.add(p);
        int[] ids=new int[nearest.size()];
        long[] data=new long[ids.length];
        byte[] kinds=new byte[ids.length];
        int i=0;
        for(var s:nearest){
            int pose=SoldierPose.flat(s.pose())?2:SoldierPose.crouching(s.pose())?1:s.pose()==SoldierPose.AIM?3:0;
            int bits=(s.side()&1) | (s.outfit()&15)<<1 | pose<<5
                    | (s.firedSince(l.getGameTime()-SoldierSnapshot.INTERVAL+1)?128:0);
            ids[i]=s.getId();
            kinds[i]=(byte)s.kind();
            data[i++]=SoldierSnapshot.pack(s.getX()-origin.getX(),s.getY()-origin.getY(),s.getZ()-origin.getZ(),s.yBodyRot,bits);
        }
        SoldierLodChannel.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new SoldierSnapshot(
                l.dimension().location(),origin.getX(),origin.getY(),origin.getZ(),ids,data,kinds));
    }
}
