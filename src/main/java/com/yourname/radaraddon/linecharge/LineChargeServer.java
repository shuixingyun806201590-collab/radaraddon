package com.yourname.radaraddon.linecharge;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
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
    /**
     * Rope exit height above the launcher's base, over the footprint centre: on the raised rails' axis (UR77-4), so the
     * rocket's tail leaves the rails exactly there and the flight carries on from the bay's pose (tools/ai/test_ur77_line_charge.py
     * checks it against assets/radaraddon/ur77/ur77.json).
     */
    public static final double EXIT_Y=1.33;
    /** Players this close (horizontally) to a rope's middle get its snapshots. */
    static final double SYNC_RANGE=400;
    private static final LineChargeBudget BUDGET=new LineChargeBudget();
    /** Transient: who already has each line's snapshot, and when it was last sent. */
    private static final Map<UUID,Set<UUID>> VIEWERS=new HashMap<>();
    private static final Map<UUID,Long> SENT=new HashMap<>();
    private static long ticks;
    private static int rotate;
    private LineChargeServer(){}

    /** Rope exit of a bay whose root cell is back (its own cell coordinates: shipyard on a ship). */
    static Vec3 exitOf(BlockPos back,Direction facing){
        return Vec3.atBottomCenterOf(back).add(facing.getStepX()*.5,EXIT_Y,facing.getStepZ()*.5);
    }

    /**
     * Fire from a launcher's root block. The world origin and launch axis are taken once here (VS ship launchers through
     * VsPhysics); after the rocket leaves, the rope lives in world coordinates. UR77-3: the axis is the bay's own (forward,
     * NOMINAL_CLIMB up), tilted with its ship; its world elevation sets the climb and the ballistic range, its plan direction
     * the rope's line. False when it cannot be fired.
     */
    public static LineChargeLaunchPose launchPose(ServerLevel level,BlockPos back,Direction facing){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))return null;
        Vec3 base=Vec3.atBottomCenterOf(back).add(facing.getStepX()*.5,0,facing.getStepZ()*.5);
        Vec3 exit=exitOf(back,facing);
        double up=LineChargeGeometry.NOMINAL_CLIMB;
        Vec3 axis=new Vec3(facing.getStepX(),up,facing.getStepZ());
        long shipId=0;
        var mount=ContraptionWeapons.current(level);
        Object ship=mount==null?VsPhysics.shipAt(level,back):mount.motherShip();
        if(mount!=null){
            exit=mount.point(exit);base=mount.point(base);axis=mount.direction(axis);shipId=mount.motherShipId();
        }else if(ship!=null){
            Vec3 w=VsPhysics.pointToWorld(ship,exit,false),b=VsPhysics.pointToWorld(ship,base,false),d=VsPhysics.directionToWorld(ship,axis,false);
            if(w==null||b==null||d==null)return null;
            exit=w;base=b;axis=d;shipId=VsPhysics.shipId(ship);
        }
        double plan=Math.hypot(axis.x,axis.z),len=axis.length();
        if(!finite(exit)||!finite(base)||!finite(axis)||!(len>1e-9)||plan/len<.3)return null; // launcher tipped too far to lay a rope
        double climb=axis.y/plan;
        double ground=new LineChargeLevelWorld(level).ground(exit.x,exit.z,exit.y,shipId);
        double range=LineChargeGeometry.range(climb,exit.y-(Double.isFinite(ground)?ground:Math.floor(base.y+1e-6)));
        return new LineChargeLaunchPose(base,exit,axis,shipId,climb,range);
    }

    private static boolean finite(Vec3 point){return point!=null&&Double.isFinite(point.x)&&Double.isFinite(point.y)&&Double.isFinite(point.z);}

    /** The unchanged native line record and admission cap remain the authority for a successful fire command. */
    public static boolean fire(ServerLevel level,BlockPos back,Direction facing,UUID owner){
        LineChargeLaunchPose pose=launchPose(level,back,facing);
        if(pose==null)return false;
        Vec3 exit=pose.exit(),axis=pose.axis();
        LineChargeLine line=LineChargeLine.create(UUID.randomUUID(),level.dimension().location().toString(),level.getGameTime(),exit.x,exit.y,exit.z,axis.x,axis.z,Math.floor(pose.base().y+1e-6));
        line.launchShip=pose.shipId();line.owner=owner;line.launcher=back.asLong();line.climb=pose.climb();line.range=pose.range();
        var mount=ContraptionWeapons.current(level);
        if(mount!=null){line.launcherEntity=mount.entity().getUUID();line.launcherLocal=mount.local().asLong();}
        if(!LineChargeSavedData.get(level).add(line))return false;
        RadarAddonMod.LOGGER.info(String.format(java.util.Locale.ROOT,"[line-charge] fired %s at %.1f %.1f %.1f dir %.2f %.2f climb %.2f range %.0f ship=%d",
            line.id,line.ox,line.oy,line.oz,line.dx,line.dz,line.climb,line.range,line.launchShip));
        return true;
    }

    /**
     * UR77-3: a ship-launched rope stays on its bay while the bay is where it fired from; once the ship has carried it more than
     * DETACH_DISTANCE away (or the ship or the bay's chunk is gone), the rope's first point drops to the ground under it.
     * Never loads a chunk to look.
     */
    static void tether(ServerLevel level,LineChargeLevelWorld world,LineChargeLine line){
        Vec3 exit=null;
        Object ship=VsPhysics.shipById(level,line.launchShip);
        if(line.launcherEntity!=null){
            var entity=level.getEntity(line.launcherEntity);
            if(entity instanceof com.simibubi.create.content.contraptions.AbstractContraptionEntity contraption){
                var mount=ContraptionWeapons.at(contraption,BlockPos.of(line.launcherLocal));
                if(mount!=null&&mount.blockEntity() instanceof LineChargeLauncherBlockEntity
                        &&mount.state().getValue(LineChargeLauncherBlock.PART)==LineChargePart.BACK){
                    exit=mount.point(exitOf(mount.original(),mount.state().getValue(LineChargeLauncherBlock.FACING)));
                }else if(contraption.getContraption()!=null){
                    var info=contraption.getContraption().getBlocks().get(BlockPos.of(line.launcherLocal));
                    if(info==null||!(info.state().getBlock() instanceof LineChargeLauncherBlock)){
                        LineChargeRun.orphan(line,level.getGameTime());return;
                    }
                }
            }
        }else if(ship!=null&&line.launcher!=Long.MIN_VALUE){
            BlockPos back=BlockPos.of(line.launcher);
            if(level.getChunkSource().getChunkNow(back.getX()>>4,back.getZ()>>4)!=null){
                var s=level.getBlockState(back);
                if(s.getBlock() instanceof LineChargeLauncherBlock)exit=VsPhysics.pointToWorld(ship,exitOf(back,s.getValue(LineChargeLauncherBlock.FACING)),false);
            }
        }
        double d=LineChargeGeometry.DETACH_DISTANCE;
        if(exit!=null&&exit.distanceToSqr(line.ox,line.oy,line.oz)<=d*d)return;
        LineChargeRun.detach(line,world.ground(line.ox,line.oz,line.oy,line.launchShip));
    }

    /** A launcher's root cell went away: its ropes are disarmed or fade out (LineChargeRun.orphan). */
    public static void launcherRemoved(ServerLevel level,BlockPos back){
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
        LineChargeSavedData data=LineChargeSavedData.get(level);
        long key=back.asLong(),now=level.getGameTime();
        var mount=ContraptionWeapons.current(level);
        for(LineChargeLine line:data.all()){
            boolean same=mount==null?line.launcherEntity==null&&line.launcher==key
                    :mount.entity().getUUID().equals(line.launcherEntity)&&mount.local().asLong()==line.launcherLocal;
            if(same){LineChargeRun.orphan(line,now);data.setDirty();}
        }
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
                if((line.launchShip!=0||line.launcherEntity!=null)&&!line.detached&&line.fadeTick==0&&(now+k)%5==0){
                    try{tether(level,world,line);}
                    catch(RuntimeException ex){
                        // The rope itself is fine; without a usable ship transform it is let go of where it lies.
                        RadarAddonMod.LOGGER.warn("[line-charge] {} could not follow ship {}, dropped off it",line.id,line.launchShip,ex);
                        line.detached=true;line.dirty=true;
                    }
                }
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
