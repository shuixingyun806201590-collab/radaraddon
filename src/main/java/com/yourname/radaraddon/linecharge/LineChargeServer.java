package com.yourname.radaraddon.linecharge;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

/** Drives every line charge once per server tick under one shared LineChargeBudget, and keeps clients in sync. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class LineChargeServer {
    /** Rope exit height above the launcher's base (top of the raised cover). */
    public static final double EXIT_Y=.9;
    /** Players this close (horizontally) to a rope's middle get its snapshots. */
    static final double SYNC_RANGE=400;
    private static final LineChargeBudget BUDGET=new LineChargeBudget();
    /** Transient: who already has each line's snapshot, and when it was last sent. */
    private static final Map<UUID,Set<UUID>> VIEWERS=new HashMap<>();
    private static final Map<UUID,Long> SENT=new HashMap<>();
    private static long ticks;
    private static int rotate;
    private LineChargeServer(){}

    /**
     * Fire from a launcher's root block. The world origin and direction are taken once here (VS ship launchers through
     * VsPhysics); after the rocket leaves, the rope lives in world coordinates. False when it cannot be fired.
     */
    public static boolean fire(ServerLevel level,BlockPos back,Direction facing,UUID owner){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))return false;
        Vec3 base=Vec3.atBottomCenterOf(back).add(facing.getStepX()*.5,0,facing.getStepZ()*.5);
        Vec3 exit=base.add(0,EXIT_Y,0),dir=new Vec3(facing.getStepX(),0,facing.getStepZ());
        long shipId=0;
        Object ship=VsPhysics.shipAt(level,back);
        if(ship!=null){
            Vec3 w=VsPhysics.pointToWorld(ship,exit,false),b=VsPhysics.pointToWorld(ship,base,false),d=VsPhysics.directionToWorld(ship,dir,false);
            if(w==null||b==null||d==null)return false;
            exit=w;base=b;dir=d;shipId=VsPhysics.shipId(ship);
        }
        if(Math.hypot(dir.x,dir.z)<.3)return false; // launcher tipped too far to lay a rope along the ground
        LineChargeLine line=LineChargeLine.create(UUID.randomUUID(),level.dimension().location().toString(),level.getGameTime(),exit.x,exit.y,exit.z,dir.x,dir.z,Math.floor(base.y+1e-6));
        line.launchShip=shipId;line.owner=owner;line.launcher=back.asLong();
        if(!LineChargeSavedData.get(level).add(line))return false;
        RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,"[line-charge] fired %s at %.1f %.1f %.1f dir %.2f %.2f ship=%d",
            line.id,line.ox,line.oy,line.oz,line.dx,line.dz,shipId));
        return true;
    }

    /** A launcher's root cell went away: its ropes are disarmed or fade out (LineChargeRun.orphan). */
    public static void launcherRemoved(ServerLevel level,BlockPos back){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
        LineChargeSavedData data=LineChargeSavedData.get(level);
        long key=back.asLong(),now=level.getGameTime();
        for(LineChargeLine line:data.all())if(line.launcher==key){LineChargeRun.orphan(line,now);data.setDirty();}
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        MinecraftServer server=ServerLifecycleHooks.getCurrentServer();
        if(server==null)return;
        ticks++;
        BUDGET.begin(ticks);
        for(ServerLevel level:server.getAllLevels()){
            if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))continue;
            LineChargeSavedData data=LineChargeSavedData.get(level);
            if(data.isEmpty())continue;
            LineChargeLevelWorld world=new LineChargeLevelWorld(level);
            List<LineChargeLine> lines=new ArrayList<>(data.all());
            int n=lines.size(),start=Math.floorMod(rotate++,n);
            long now=level.getGameTime();
            for(int k=0;k<n;k++){
                LineChargeLine line=lines.get((start+k)%n);
                boolean drop;
                try{drop=LineChargeRun.step(line,world,BUDGET,now);}
                catch(RuntimeException ex){
                    // A broken record must not wedge the queue or repeat damage every tick: log it and drop it.
                    RadarAddonMod.LOGGER.error("[line-charge] {} failed in state {}, dropped",line.id,line.state,ex);
                    drop=true;
                }
                if(line.state!=LineChargeLine.DONE&&line.state!=LineChargeLine.ABORTED||line.dirty)data.setDirty();
                if(drop){data.lines.remove(line.id);data.setDirty();removed(level,line.id);continue;}
                sync(level,line,now);
            }
        }
    }

    private static void sync(ServerLevel level,LineChargeLine line,long now){
        Set<UUID> viewers=VIEWERS.computeIfAbsent(line.id,k->new HashSet<>());
        boolean due=line.dirty&&now-SENT.getOrDefault(line.id,Long.MIN_VALUE/2)>=5;
        if(!due&&now%20!=0)return;
        double mx=line.x(Math.max(line.end,line.probedTo)*.5),mz=line.z(Math.max(line.end,line.probedTo)*.5);
        Set<UUID> inRange=new HashSet<>();
        LineChargeSyncPacket packet=null;
        for(ServerPlayer p:level.players()){
            if(Math.hypot(p.getX()-mx,p.getZ()-mz)>SYNC_RANGE)continue;
            inRange.add(p.getUUID());
            if(due||!viewers.contains(p.getUUID())){
                if(packet==null)packet=LineChargeSyncPacket.of(line);
                LineChargeSyncPacket send=packet;
                LineChargeNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),send);
            }
        }
        viewers.retainAll(inRange);viewers.addAll(inRange);
        if(due){line.dirty=false;SENT.put(line.id,now);}
    }
    /** Removal goes to everyone in the dimension: a player who walked out of range still holds the old snapshot. */
    private static void removed(ServerLevel level,UUID id){
        VIEWERS.remove(id);SENT.remove(id);
        LineChargeSyncPacket packet=LineChargeSyncPacket.removal(id);
        for(ServerPlayer p:level.players())LineChargeNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),packet);
    }
    /** A player who logs in or changes dimension gets every nearby snapshot again on the next range check. */
    private static void forget(UUID player){for(Set<UUID> v:VIEWERS.values())v.remove(player);}
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event){forget(event.getEntity().getUUID());}
    @SubscribeEvent public static void changed(PlayerEvent.PlayerChangedDimensionEvent event){forget(event.getEntity().getUUID());}
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event){forget(event.getEntity().getUUID());}
    @SubscribeEvent public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){VIEWERS.clear();SENT.clear();ticks=0;rotate=0;}
}
