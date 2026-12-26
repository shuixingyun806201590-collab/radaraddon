package com.yourname.radaraddon.eo;

import java.util.*;
import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.wingman.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Real-world runtime adapter; the assembled BE stays in Create's own level. */
public final class EoWingmanDevice extends LaserTargetingPodBlockEntity {
    private final LoyalWingmanEntity wingman;
    private final BlockPos local;
    private final LaserTargetingPodBlockEntity stored;
    private UUID viewer;
    private List<LaserPodRackScan.Slot> racks=List.of();
    private boolean dirty;
    private long lastFire=-100;
    EoWingmanDevice(ServerLevel level,BlockPos station,LoyalWingmanEntity wm,BlockPos local,LaserTargetingPodBlockEntity stored){
        super(station,stored.getBlockState());this.wingman=wm;this.local=local.immutable();this.stored=stored;
        load(stored.saveWithFullMetadata());setLevel(level);
    }
    public LoyalWingmanEntity wingman(){return wingman;}
    public BlockPos localPod(){return local;}
    public boolean live(){return wingman.isAlive()&&wingman.getContraption()!=null
            &&wingman.getContraption().presentBlockEntities.get(local)==stored;}
    @Override public UUID getUser(){return viewer;}
    @Override public boolean setUser(UUID user){
        if(user!=null&&viewer!=null&&!viewer.equals(user))return false;
        UUID old=viewer;viewer=user;
        if(user==null){eo().close();if(old!=null)WingmanPilotIndex.exitEo(old);}
        return true;
    }
    @Override public void setChanged(){dirty=true;}
    @Override public void onLoad(){}
    /** Flush before Create serializes its block entities; no per-tick NBT transport. */
    public void flush(){
        if(!dirty||!live())return;
        CompoundTag saved=saveWithFullMetadata();stored.load(saved);dirty=false;
        var info=wingman.getContraption().getBlocks().get(local);
        if(info!=null)wingman.getContraption().getBlocks().put(local,
                new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(local,info.state(),stored.saveWithFullMetadata()));
    }
    @Override public boolean eoCanUse(ServerPlayer player){
        return live()&&player!=null&&player.level()==level&&level.hasChunkAt(worldPosition)
                &&WingmanOps.isStationBlock(level,worldPosition)&&WingmanLaserBridge.allow(player,worldPosition,this);
    }
    @Override public long eoOwnShipId(){return 0;}
    @Override public Vec3 eoDirection(float yaw,float pitch){
        Direction face=getBlockState().getValue(LaserTargetingPodBlock.FACING);
        double y=Math.atan2(-face.getStepX(),face.getStepZ())+Math.toRadians(Mth.clamp(yaw,-MAX_YAW,MAX_YAW));
        double p=Math.toRadians(Mth.clamp(pitch,MIN_PITCH,MAX_PITCH));
        return wingman.applyRotation(new Vec3(-Math.sin(y)*Math.cos(p),-Math.sin(p),Math.cos(y)*Math.cos(p)),1).normalize();
    }
    @Override public Vec3 computeLookDir(BlockState state){return eoDirection(getYawOffset(),getPitchOffset());}
    @Override public Vec3 eoOrigin(){
        Vec3 mount=wingman.toCameraGlobal(Vec3.atCenterOf(local).add(visualShiftWorld(null)),1);
        Direction face=getBlockState().getValue(LaserTargetingPodBlock.FACING);
        Vec3 forward=wingman.applyRotation(Vec3.atLowerCornerOf(face.getNormal()),1).normalize();
        return EoOptics.opticalTip(getBlockState(),mount,computeLookDir(getBlockState()),null,forward);
    }
    @Override public void eoSlewToward(Vec3 world,float maxDegrees){
        if(world==null||world.lengthSqr()<1e-12)return;
        Vec3 d=wingman.reverseRotation(world,1).normalize();
        Direction face=getBlockState().getValue(LaserTargetingPodBlock.FACING);
        double base=Math.toDegrees(Math.atan2(-face.getStepX(),face.getStepZ()));
        float y=Mth.clamp(Mth.wrapDegrees((float)(Math.toDegrees(Math.atan2(-d.x,d.z))-base)),-MAX_YAW,MAX_YAW);
        float p=Mth.clamp((float)Math.toDegrees(Math.asin(Mth.clamp(-d.y,-1,1))),MIN_PITCH,MAX_PITCH);
        float dy=y-getYawOffset(),dp=p-getPitchOffset();double length=Math.hypot(dy,dp),scale=length>maxDegrees?maxDegrees/length:1;
        setLook(getYawOffset()+(float)(dy*scale),getPitchOffset()+(float)(dp*scale));
    }
    @Override public boolean eoCanAimAt(Vec3 worldPoint){
        Vec3 origin=eoOrigin();
        if(!OpticalTargetRef.finite(worldPoint)||!OpticalTargetRef.finite(origin))return false;
        Vec3 delta=worldPoint.subtract(origin);
        if(delta.lengthSqr()<1e-12)return false;
        Vec3 d=wingman.reverseRotation(delta,1);
        if(!OpticalTargetRef.finite(d)||d.lengthSqr()<1e-12)return false;
        d=d.normalize();
        Direction face=getBlockState().getValue(LaserTargetingPodBlock.FACING);
        double base=Math.toDegrees(Math.atan2(-face.getStepX(),face.getStepZ()));
        double yaw=Mth.wrapDegrees((float)(Math.toDegrees(Math.atan2(-d.x,d.z))-base));
        double pitch=Math.toDegrees(Math.asin(Mth.clamp(-d.y,-1,1)));
        return yaw>=-MAX_YAW-1e-9&&yaw<=MAX_YAW+1e-9&&pitch>=MIN_PITCH-1e-9&&pitch<=MAX_PITCH+1e-9;
    }
    @Override public Vec3 eoRackOrigin(BlockPos rack){return EoWingmanStations.rackOrigin((ServerLevel)level,rack);}
    @Override public Vec3 eoRackDirection(BlockPos rack){return EoWingmanStations.rackDirection((ServerLevel)level,rack);}
    @Override public void refreshRackCache(){
        List<LaserPodRackScan.Slot> next=new ArrayList<>();if(live())ContraptionRackAccess.collectOn(wingman,next);
        racks=List.copyOf(next);if(getSelectedRackSlot()>=racks.size())setSelectedRackSlot(0);
    }
    @Override public BlockPos eoSelectedRack(){
        if(racks.isEmpty())return null;
        BlockPos rack=racks.get(Mth.clamp(getSelectedRackSlot(),0,racks.size()-1)).pos();
        return EoWingmanStations.ownsRack((ServerLevel)level,rack,wingman)?rack:null;
    }
    @Override public void syncRacksToUser(){syncRacksToUserKeyed(worldPosition);}
    @Override public void syncRacksToUserKeyed(BlockPos key){
        if(!(level instanceof ServerLevel server)||viewer==null)return;
        ServerPlayer player=server.getServer().getPlayerList().getPlayer(viewer);if(player==null)return;
        List<LaserPodRackEntry> entries=new ArrayList<>();
        for(var rack:racks)entries.add(new LaserPodRackEntry(rack.pos(),rack.loaded(),rack.count(),rack.kind()));
        RadarAddonNetwork.sendToClient(player,new LaserPodRackSyncPacket(worldPosition,getSelectedRackSlot(),entries));
    }
    @Override public void eoPublishObservation(){/* OpticalLaserSources owns the authoritative source; no legacy station-key overwrite. */}
    @Override public boolean eoFireReady(ServerLevel server){
        BlockPos rack=eoSelectedRack();if(rack==null)return false;
        var slot=racks.stream().filter(s->s.pos().equals(rack)).findFirst().orElse(null);
        WeaponLaunchContext context=eo().launchContext(server.getGameTime());
        return slot!=null&&slot.loaded()&&context!=null&&LaserPodRackScan.supportsOpticalMode(slot.kind(),context.mode());
    }
    @Override public String tryFireSelectedRack(ServerPlayer player){
        if(!(level instanceof ServerLevel server)||!player.getUUID().equals(viewer)||!eoCanUse(player))return "§c无人机光电会话无效";
        long now=server.getGameTime();if(now-lastFire<8)return "§7发射冷却中";
        refreshRackCache();BlockPos rack=eoSelectedRack();if(rack==null)return "§c挂架为空";
        var slot=racks.stream().filter(s->s.pos().equals(rack)).findFirst().orElse(null);
        if(slot==null||!slot.loaded())return "§c挂架为空";
        WeaponLaunchContext context=eo().launchContext(now);if(context==null)return "§e"+eo().weaponState();
        if(!LaserPodRackScan.supportsOpticalMode(slot.kind(),context.mode()))return "§c该武器不支持所选导引头";
        Entity fired=OpticalWeaponService.fireUsing(server,rack,context,()->ContraptionRackAccess.tryFireOn(server,wingman,rack));
        if(fired==null)return "§c武器未截获或发射失败";
        OpticalWeaponService.rememberBombLaser(fired,slot.kind(),context,eo().laserGroup());
        lastFire=now;WingmanContactRegistry.stampLaunch(fired,wingman);wingman.fireAsk=false;
        if(server.hasChunkAt(worldPosition)&&server.getExistingBlockEntity(worldPosition) instanceof DroneStationBlockEntity station)station.setFireAsk(false);
        refreshRackCache();syncRacksToUser();
        RadarAddonNetwork.sendToClient(player,new LaserPodMunitionSpawnPacket(fired.getId(),fired.getUUID()));
        return "§a"+context.mode().name()+" 已发射";
    }
}
