package com.yourname.radaraddon.eo;

import java.util.UUID;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.munition.MunitionLoad;
import com.yourname.radaraddon.network.LaserPodMunitionSpawnPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** In-memory adapter for a loaded rack's seeker. Never installed/saved as a world block entity. */
public class EoRackDevice extends LaserTargetingPodBlockEntity {
    private final EoFlightLaserLink flightLaser=new EoFlightLaserLink(this);
    private UUID viewer;
    private float headYaw, headPitch;
    private long lastFire = Long.MIN_VALUE;
    public EoRackDevice(ServerLevel level, BlockPos rack) {
        super(rack, displayState(level, rack)); setLevel(level);
    }
    protected EoRackDevice(ServerLevel level,BlockPos rack,BlockState display) { super(rack,display);setLevel(level); }
    private static BlockState displayState(ServerLevel level, BlockPos rack) {
        Direction facing = RackVsLaunch.facing(level.getBlockState(rack));
        if (facing.getAxis() == Direction.Axis.Y) facing = Direction.NORTH;
        return RadarAddonMod.LASER_TARGETING_POD_BLOCK.get().defaultBlockState().setValue(LaserTargetingPodBlock.FACING, facing);
    }
    public LaserPodRackScan.Slot slot() {
        if (!(level instanceof ServerLevel server) || !server.hasChunkAt(worldPosition)) return null;
        return LaserPodRackScan.classify(server, server.getBlockState(worldPosition), worldPosition, server.getExistingBlockEntity(worldPosition));
    }
    public boolean usable() {
        var slot = slot();
        return slot != null && slot.loaded() && (LaserPodRackScan.isOpticalSeekerKind(slot.kind())
                || LaserPodRackScan.isLaserSeekerKind(slot.kind()) || LaserPodRackScan.isDualModeBombKind(slot.kind()) || slot.kind() == 9);
    }
    @Override public UUID getUser() { return viewer; }
    @Override public boolean setUser(UUID user) {
        if (user != null && viewer != null && !user.equals(viewer)) return false;
        if(user==null){
            if(level instanceof ServerLevel server&&eo().hasSession())EoRackSessionHistory.retire(server,viewer,eo().session().id());
            flightLaser.detach();
        }
        viewer = user; if (user == null) eo().close(); return true;
    }
    public void beginView(ServerPlayer player,com.yourname.radaraddon.eo.net.EoIntentPacket packet){
        if(EoRackSessionHistory.retired(player.serverLevel(),player.getUUID(),packet.session()))return;
        UUID old=eo().hasSession()?eo().session().id():null;
        boolean same=player.getUUID().equals(eo().session().operator())&&packet.session().equals(eo().session().id());
        eo().begin(player,packet.session());
        if(!same&&player.getUUID().equals(eo().session().operator())&&packet.session().equals(eo().session().id())){
            EoRackSessionHistory.retire(player.serverLevel(),player.getUUID(),old);
            flightLaser.begin(player,packet.mode()==com.yourname.radaraddon.eo.net.EoIntentPacket.BEGIN_FLIGHT_SUBVIEW);
            eo().send(player);
        }
    }
    @Override public boolean eoHandleLaserLink(ServerPlayer player,com.yourname.radaraddon.eo.net.EoIntentPacket packet){return flightLaser.handle(player,packet);}
    @Override public EoStationRuntime eoLaserDelegate(){return flightLaser.delegate();}
    @Override public void setChanged() { /* Only OpticalWeaponService persists actual rack presets. */ }
    @Override public void onLoad() { /* This adapter is not a registered world block entity. */ }
    @Override public void refreshRackCache() {}
    @Override public BlockPos eoSelectedRack() { return worldPosition; }
    @Override public void syncRacksToUser() {}
    @Override public void syncRacksToUserKeyed(BlockPos key) {}
    @Override public void eoPublishObservation() { /* A seeker head has no laser transmitter. */ }
    @Override public boolean eoCanIlluminate() { return false; }
    @Override public boolean eoCanUse(ServerPlayer player) {
        if (player == null || player.level() != level || !usable()) return false;
        if(level instanceof ServerLevel server && com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(server,worldPosition)) return false;
        double distance = player.position().distanceToSqr(eoOrigin());
        if (distance <= MAX_USE_DIST * MAX_USE_DIST) return true;
        if (distance > MAX_USE_DIST_SAME_SHIP * MAX_USE_DIST_SAME_SHIP) return false;
        long rackShip = VsPhysics.shipId(VsPhysics.shipAt(level, worldPosition));
        Vec3 at = player.getVehicle() == null ? player.position() : player.getVehicle().position();
        return rackShip != 0L && rackShip == VsPhysics.shipId(VsPhysics.shipAt(level, BlockPos.containing(at)));
    }
    @Override public Vec3 eoOrigin() {
        if(level.getBlockState(worldPosition).getBlock() instanceof com.yourname.radaraddon.fleet.FleetLauncherBlock f
                && f.kind==com.yourname.radaraddon.fleet.FleetLauncherKind.KH38MT_RACK)
            return RackVsLaunch.opticalOrigin(level,worldPosition);
        Direction face=RackVsLaunch.facing(level.getBlockState(worldPosition));
        Vec3 local=new Vec3(worldPosition.getX()+.5+face.getStepX()*2.6,
                worldPosition.getY()-1+face.getStepY()*2.6,worldPosition.getZ()+.5+face.getStepZ()*2.6);
        Object ship=VsPhysics.shipAt(level,worldPosition);
        Vec3 point=ship==null?local:VsPhysics.pointToWorld(ship,local,false);
        return point==null?local:point;
    }
    @Override public float getYawOffset() { return headYaw; }
    @Override public float getPitchOffset() { return headPitch; }
    @Override public void setLook(float yaw, float pitch) { headYaw=Mth.clamp(yaw,-60,60); headPitch=Mth.clamp(pitch,-60,60); }
    private Vec3 mountDirection(Vec3 local) {
        Object ship=VsPhysics.shipAt(level,worldPosition);
        Vec3 world=ship==null?local:VsPhysics.directionToWorld(ship,local,false);
        return world==null?local:world.normalize();
    }
    private Vec3 forward() {
        Direction face=RackVsLaunch.facing(level.getBlockState(worldPosition));
        return mountDirection(new Vec3(face.getStepX(),face.getStepY(),face.getStepZ()));
    }
    private Vec3 right(Vec3 forward) {
        Direction face=RackVsLaunch.facing(level.getBlockState(worldPosition));
        Vec3 localUp=face.getAxis()==Direction.Axis.Y?new Vec3(0,0,-face.getStepY()):new Vec3(0,1,0);
        return forward.cross(mountDirection(localUp)).normalize();
    }
    @Override public Vec3 computeLookDir(BlockState state) { return eoDirection(headYaw,headPitch); }
    @Override public Vec3 eoDirection(float yaw, float pitch) {
        Vec3 f=forward(),r=right(f),up=r.cross(f).normalize();
        double y=Math.toRadians(Mth.clamp(yaw,-60,60)),p=Math.toRadians(Mth.clamp(pitch,-60,60));
        return f.scale(Math.cos(y)*Math.cos(p)).add(r.scale(Math.sin(y)*Math.cos(p))).subtract(up.scale(Math.sin(p))).normalize();
    }
    @Override public void eoSlewToward(Vec3 world,float maxDegrees) {
        if(world==null||world.lengthSqr()<1e-12)return;
        Vec3 f=forward(),r=right(f),up=r.cross(f).normalize(),d=world.normalize();
        float yaw=Mth.clamp((float)Math.toDegrees(Math.atan2(d.dot(r),d.dot(f))),-60,60);
        float pitch=Mth.clamp((float)Math.toDegrees(-Math.asin(Mth.clamp(d.dot(up),-1,1))),-60,60);
        double length=Math.hypot(yaw-headYaw,pitch-headPitch),scale=length>maxDegrees?maxDegrees/length:1;
        setLook(headYaw+(float)((yaw-headYaw)*scale),headPitch+(float)((pitch-headPitch)*scale));
    }
    /** A laser release additionally needs the explicit flight-view lease on a live physical pod. */
    @Override public boolean eoFireReady(ServerLevel server) {
        var slot = slot(); if (slot == null || !slot.loaded() || MunitionLoad.denyReason(server,worldPosition,slot)!=null) return false;
        WeaponLaunchContext context = eo().launchContext(server.getGameTime());
        return context!=null&&(context.mode()!=WeaponSeekerMode.LASER||flightLaser.canFire(server,context))
                &&LaserPodRackScan.supportsOpticalMode(slot.kind(),context.mode());
    }
    @Override public String tryFireSelectedRack(ServerPlayer player) {
        if (!(level instanceof ServerLevel server) || !player.getUUID().equals(viewer) || !eoCanUse(player)) return "§c导引头会话无效";
        if (lastFire != Long.MIN_VALUE && server.getGameTime()-lastFire<8) return "§7发射冷却中";
        var slot = slot(); if (slot == null || !slot.loaded()) return "§c挂架为空";
        String denied = MunitionLoad.denyReason(server,worldPosition,slot); if(denied!=null)return denied;
        WeaponLaunchContext context = eo().launchContext(server.getGameTime());
        if(context==null)return "§e"+eo().weaponState();
        if(context.mode()==WeaponSeekerMode.LASER&&!flightLaser.canFire(server,context))return "§c激光制导：本机吊舱未有效照射";
        if(!LaserPodRackScan.supportsOpticalMode(slot.kind(),context.mode()))return "§c该武器不支持所选导引头";
        Entity fired=OpticalWeaponService.fire(server,worldPosition,context);
        if(fired==null)return "§c武器未截获或发射失败";
        OpticalWeaponService.rememberBombLaser(fired,slot.kind(),context,eo().laserGroup());
        lastFire=server.getGameTime();
        if(slot.kind()==LaserPodRackScan.KIND_VIKHR)flightLaser.syncRacks(player);
        RadarAddonNetwork.sendToClient(player,new LaserPodMunitionSpawnPacket(fired.getId(),fired.getUUID()));
        return "§a"+context.mode().name()+" 已发射";
    }
}
