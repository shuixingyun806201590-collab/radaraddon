package com.yourname.radaraddon.eo;

import java.util.*;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.eo.net.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.wingman.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** One runtime per physical wingman pod. The entity ticker is the only updater. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class EoWingmanStations {
    private static final Map<ServerLevel,Map<UUID,Map<BlockPos,EoWingmanDevice>>> WORLDS=new IdentityHashMap<>();
    private static final Map<ServerLevel,Map<BlockPos,List<EoWingmanRack>>> RACKS=new IdentityHashMap<>();
    private EoWingmanStations(){}
    public static EoWingmanDevice podOn(LoyalWingmanEntity wm,BlockPos local){
        if(wm==null||local==null||!(wm.level() instanceof ServerLevel level)||!VsPhysics.isLiveLevel(level)||!wm.isAlive()||wm.getContraption()==null)return null;
        if(!(wm.getContraption().presentBlockEntities.get(local) instanceof LaserTargetingPodBlockEntity stored))return null;
        BlockPos station=wm.stationBlock();if(station==null||station.equals(BlockPos.ZERO))station=DroneStationIndex.stationOf(wm.getUUID());
        if(station==null||station.equals(BlockPos.ZERO))return null;
        var devices=WORLDS.computeIfAbsent(level,l->new HashMap<>()).computeIfAbsent(wm.getUUID(),id->new HashMap<>());
        EoWingmanDevice old=devices.get(local);
        if(old!=null&&old.live()&&old.getBlockPos().equals(station))return old;
        if(old!=null){old.flush();old.eo().remove(level);old.setUser(null);}
        EoWingmanDevice next=new EoWingmanDevice(level,station,wm,local,stored);devices.put(local.immutable(),next);
        registerRacks(level,wm);next.refreshRackCache();return next;
    }
    public static EoWingmanDevice resolve(ServerPlayer player,BlockPos station){
        if(player==null||station==null||!player.serverLevel().hasChunkAt(station)||!WingmanOps.isStationBlock(player.level(),station))return null;
        LoyalWingmanEntity wm=WingmanOps.resolveWingman(player.serverLevel(),player,station);if(wm==null)return null;
        BlockPos local=WingmanPilotIndex.localPodOf(player.getUUID());if(local==null)local=wm.firstLocalPod();
        EoWingmanDevice device=podOn(wm,local);
        return device!=null&&station.equals(device.getBlockPos())?device:null;
    }
    public static boolean handle(ServerPlayer player,EoIntentPacket packet){
        if(!player.serverLevel().hasChunkAt(packet.pos())||!WingmanOps.isStationBlock(player.level(),packet.pos()))return false;
        EoWingmanDevice device=resolve(player,packet.pos());
        if(device==null||!device.eoCanUse(player))return true;
        if(packet.action()==EoAction.BEGIN){
            if(device.getUser()!=null&&!player.getUUID().equals(device.getUser()))return true;
            var all=WORLDS.get(player.serverLevel());
            if(all!=null)for(var devices:all.values())for(var old:devices.values())
                if(old!=device&&player.getUUID().equals(old.getUser()))old.setUser(null);
            if(!device.setUser(player.getUUID()))return true;
            WingmanPilotIndex.enterEo(player.getUUID(),packet.pos(),device.wingman().getUUID(),device.localPod());
            device.refreshRackCache();device.syncRacksToUser();device.eo().begin(player,packet.session());
        }else if(player.getUUID().equals(device.getUser()))device.eo().intent(player,packet);
        return true;
    }
    public static void tick(LoyalWingmanEntity wm){
        if(wm==null||!(wm.level() instanceof ServerLevel level)||!VsPhysics.isLiveLevel(level)||!wm.isAlive()||wm.getContraption()==null)return;
        if(wm.tickCount%10==0)registerRacks(level,wm);
        for(var entry:wm.getContraption().presentBlockEntities.entrySet()){
            if(!(entry.getValue() instanceof LaserTargetingPodBlockEntity))continue;
            EoWingmanDevice device=podOn(wm,entry.getKey());if(device==null)continue;
            UUID user=device.getUser();ServerPlayer player=user==null?null:level.getServer().getPlayerList().getPlayer(user);
            if(user!=null&&(player==null||!device.eoCanUse(player))){
                if(player!=null)RadarAddonNetwork.sendToClient(player,new ExitLaserPodPacket(device.getBlockPos()));device.setUser(null);
            }
            device.eo().tick(level);
            if(wm.tickCount%10==0&&device.getUser()!=null){device.refreshRackCache();device.syncRacksToUser();}
        }
        var all=WORLDS.get(level);var devices=all==null?null:all.get(wm.getUUID());if(devices==null)return;
        devices.values().removeIf(d->{if(d.live())return false;d.eo().remove(level);d.setUser(null);return true;});
    }
    public static void flush(LoyalWingmanEntity wm){
        if(!(wm.level() instanceof ServerLevel level))return;
        var all=WORLDS.get(level);var devices=all==null?null:all.get(wm.getUUID());if(devices!=null)for(var device:devices.values())device.flush();
    }
    public static void remove(LoyalWingmanEntity wm){
        if(!(wm.level() instanceof ServerLevel level))return;
        flush(wm);var all=WORLDS.get(level);var devices=all==null?null:all.remove(wm.getUUID());
        if(devices!=null)for(var d:devices.values()){d.eo().remove(level);d.setUser(null);}
        removeRacks(level,wm);
    }
    private static void removeRacks(ServerLevel level,LoyalWingmanEntity wm){
        var racks=RACKS.get(level);if(racks==null)return;
        racks.values().removeIf(list->{list.removeIf(r->r.wingman()==wm);return list.isEmpty();});
    }
    private static void registerRacks(ServerLevel level,LoyalWingmanEntity wm){
        removeRacks(level,wm);if(wm.getContraption()==null||wm.getContraption().anchor==null)return;
        var racks=RACKS.computeIfAbsent(level,l->new HashMap<>());
        List<LaserPodRackScan.Slot> slots=new ArrayList<>();ContraptionRackAccess.collectOn(wm,slots);
        for(var slot:slots){BlockPos local=slot.pos().subtract(wm.getContraption().anchor);
            racks.computeIfAbsent(slot.pos(),p->new ArrayList<>()).add(new EoWingmanRack(wm,local,slot.pos()));}
    }
    private static EoWingmanRack rack(ServerLevel level,BlockPos pos){
        if(level==null||pos==null||!VsPhysics.isLiveLevel(level))return null;
        var all=RACKS.get(level);var list=all==null?null:all.get(pos);if(list==null)return null;
        list.removeIf(r->!r.wingman().isAlive()||r.wingman().getContraption()==null||!r.wingman().getContraption().getBlocks().containsKey(r.local()));
        if(list.size()!=1)return null; // Never guess between re-used assembly anchors.
        if(level.hasChunkAt(pos)&&!level.getBlockState(pos).isAir())return null;
        return list.get(0);
    }
    public static BlockEntity rackEntity(ServerLevel level,BlockPos pos){
        var r=rack(level,pos);return r==null?null:r.wingman().getContraption().presentBlockEntities.get(r.local());
    }
    public static boolean ownsRack(ServerLevel level,BlockPos pos,LoyalWingmanEntity wm){var r=rack(level,pos);return r!=null&&r.wingman()==wm;}
    static OpticalRayHit ownMask(ServerLevel level,Vec3 from,Vec3 to,OpticalChannel channel,List<OpticalGlassHit> glass){
        var all=WORLDS.get(level);if(all==null)return null;OpticalRayHit nearest=null;
        for(var devices:all.values()){
            if(devices.isEmpty())continue;LoyalWingmanEntity wm=devices.values().iterator().next().wingman();
            if(!wm.isAlive())continue;
            double margin=3.6; // Actual muzzle/optic protrusion; aircraft bounds themselves are never capped.
            for(var device:devices.values())margin=Math.max(margin,device.visualShiftWorld(null).length()+
                    LaserTargetingPodBlockEntity.TIP_OUT_EO2_HEAD+LaserTargetingPodBlockEntity.TIP_OUT_EO2_LOOK);
            if(!wm.getBoundingBox().inflate(margin).contains(from))continue;
            boolean own=wm.getBoundingBox().contains(from);
            if(!own)for(var device:devices.values())if(device.live()&&device.eoOrigin().distanceToSqr(from)<.0001){own=true;break;}
            // The actual rack muzzle is allowed outside the fuselage bounds too.
            if(!own){var racks=RACKS.get(level);if(racks!=null)for(var list:racks.values())for(var rack:list)
                if(rack.wingman()==wm){Vec3 muzzle=rackOrigin(level,rack.original());if(muzzle!=null&&muzzle.distanceToSqr(from)<.0001){own=true;break;}}}
            if(!own)continue;
            OpticalRayHit hit=OpticalWingmanMask.trace(wm,from,to,channel,glass);
            if(hit!=null&&(nearest==null||from.distanceToSqr(hit.point())<from.distanceToSqr(nearest.point())))nearest=hit;
        }
        return nearest;
    }
    public static BlockState rackState(ServerLevel level,BlockPos pos){
        var r=rack(level,pos);if(r==null)return null;var info=r.wingman().getContraption().getBlocks().get(r.local());return info==null?null:info.state();
    }
    public static CompoundTag rackData(ServerLevel level,BlockPos pos){
        var r=rack(level,pos);if(r==null)return null;
        BlockEntity be=r.wingman().getContraption().presentBlockEntities.get(r.local());if(be!=null)return be.getPersistentData();
        CompoundTag data=r.wingman().getPersistentData();String key="radaraddon_eo_rack_"+r.local().asLong();
        if(!data.contains(key))data.put(key,new CompoundTag());return data.getCompound(key);
    }
    public static Vec3 rackOrigin(ServerLevel level,BlockPos pos){
        var r=rack(level,pos);if(r==null)return null;
        Direction face=RackVsLaunch.facing(rackState(level,pos));
        Vec3 local=new Vec3(r.local().getX()+.5+face.getStepX()*2.6,r.local().getY()-1+face.getStepY()*2.6,r.local().getZ()+.5+face.getStepZ()*2.6);
        if(rackState(level,pos).getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f
            && f.kind==com.yourname.radaraddon.fleet.FleetLauncherKind.KH38MT_RACK)
            local=com.yourname.radaraddon.fleet.Kh38Mount.seekerOrigin(r.local(),face);
        return r.wingman().toCameraGlobal(local,1);
    }
    public static Vec3 rackDirection(ServerLevel level,BlockPos pos){
        var r=rack(level,pos);if(r==null)return null;Direction face=RackVsLaunch.facing(rackState(level,pos));
        return r.wingman().applyRotation(Vec3.atLowerCornerOf(face.getNormal()),1).normalize();
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){for(var all:WORLDS.values())for(var devices:all.values())for(var d:devices.values())if(e.getEntity().getUUID().equals(d.getUser()))d.setUser(null);}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof ServerLevel level){WORLDS.remove(level);RACKS.remove(level);}}
    @SubscribeEvent public static void stop(ServerStoppedEvent e){WORLDS.clear();RACKS.clear();}
}
