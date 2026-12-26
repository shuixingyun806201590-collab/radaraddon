package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.backend.CrewRackTarget;
import com.yourname.radaraddon.eo.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Runtime seeker for one selected crew weapon. It is never installed as a synthetic world block. */
public final class CrewOpticalDevice extends EoRackDevice {
    final long vehicle,epoch;
    final UUID operator;
    final ServerLevel server;
    final CrewGunBackend backend;
    private final CrewRackTarget mount;
    private final Block physical;
    private final CompoundTag transientPreset=new CompoundTag();
    long lastIntent,lastFire=Long.MIN_VALUE/2;
    CrewOpticalDevice(ServerPlayer player,long vehicle,long epoch,CrewGunBackend backend,CrewRackTarget mount) {
        super(player.serverLevel(),mount.position(),RadarAddonMod.LASER_TARGETING_POD_BLOCK.get().defaultBlockState());
        this.server=player.serverLevel();this.operator=player.getUUID();this.vehicle=vehicle;this.epoch=epoch;
        this.backend=backend;this.mount=mount;this.physical=mount.state().getBlock();lastIntent=server.getGameTime();
        setUser(operator);
    }
    public CrewRackTarget mount() { return mount; }
    public boolean live() { var state=mount.state();return state!=null && state.getBlock()==physical && mount.optical() && mount.opticalFrame()!=null; }
    public CompoundTag rackData() { var be=mount.block();return be==null?transientPreset:be.getPersistentData(); }
    public Vec3 savedGpsAim() { return mount.target().point(); }
    @Override public LaserPodRackScan.Slot slot() { return mount==null?null:mount.opticalSlot(); }
    @Override public boolean eoCanUse(ServerPlayer player) {
        return player!=null && player.serverLevel()==server && operator.equals(player.getUUID()) && live()
            && CrewGun.opticalAccess(player,vehicle,epoch,mount.position());
    }
    @Override public long eoOwnShipId() { return vehicle; }
    @Override public Vec3 eoOrigin() { var f=mount.opticalFrame();return f==null?null:f.origin(); }
    @Override public Vec3 eoDirection(float yaw,float pitch) { var f=mount.opticalFrame();return f==null?null:f.direction(Mth.clamp(yaw,-60,60),Mth.clamp(pitch,-60,60)); }
    @Override public void eoSlewToward(Vec3 world,float maxDegrees) {
        var f=mount.opticalFrame();if(f==null || world==null || world.lengthSqr()<1e-12) return;
        var d=world.normalize();var right=f.forward().cross(f.up()).normalize();
        float yaw=Mth.clamp((float)Math.toDegrees(Math.atan2(d.dot(right),d.dot(f.forward()))),-60,60);
        float pitch=Mth.clamp((float)Math.toDegrees(-Math.asin(Mth.clamp(d.dot(f.up()),-1,1))),-60,60);
        double length=Math.hypot(yaw-getYawOffset(),pitch-getPitchOffset()),scale=length>maxDegrees?maxDegrees/length:1;
        setLook(getYawOffset()+(float)((yaw-getYawOffset())*scale),getPitchOffset()+(float)((pitch-getPitchOffset())*scale));
    }
    @Override public Vec3 eoRackOrigin(BlockPos rack) { return worldPosition.equals(rack)?eoOrigin():null; }
    @Override public Vec3 eoRackDirection(BlockPos rack) { var f=mount.opticalFrame();return worldPosition.equals(rack)&&f!=null?f.forward():null; }
    @Override public boolean eoFireReady(ServerLevel level) {
        var s=slot();var c=eo().launchContext(server.getGameTime());
        return s!=null && s.loaded() && c!=null && LaserPodRackScan.supportsOpticalMode(s.kind(),c.mode())
            && !backend.firePending(server,ship()) && backend.readout(server,ship()).ready();
    }
    Object ship() { return com.yourname.radaraddon.vs2.VsPhysics.shipAt(server,worldPosition); }
    @Override public String tryFireSelectedRack(ServerPlayer player) {
        if(!eoCanUse(player) || CrewGun.mountOperator(server,worldPosition)!=player) return "§c车组光电控制已失效";
        long now=server.getGameTime();if(now-lastFire<8 || backend.firePending(server,ship()))return "§7发射准备中";
        var s=slot();var c=eo().launchContext(now);
        if(s==null || !s.loaded())return "§c挂架为空";
        if(c==null)return "§e"+eo().weaponState();
        if(!LaserPodRackScan.supportsOpticalMode(s.kind(),c.mode()))return "§c该武器不支持所选导引头";
        if(!backend.readout(server,ship()).ready())return "§e武器尚未对准或装填未完成";
        var fired=OpticalWeaponService.fireUsing(server,worldPosition,c,()->backend.fire(server,ship(),now));
        if(fired==null) {
            if(backend.firePending(server,ship())) { lastFire=now;return "§e发射已接受，等待弹盖与原生出弹"; }
            return "§c武器未截获或发射失败";
        }
        OpticalWeaponService.rememberBombLaser(fired,s.kind(),c,eo().laserGroup());
        lastFire=now;return "§a"+c.mode().name()+" 已发射";
    }
}
