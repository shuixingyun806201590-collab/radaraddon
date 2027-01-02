package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.turret.TurretLease;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.turret.TurretWrecks;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsWheelInducer;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import static com.yourname.radaraddon.tank.TankInputPacket.*;
import static com.yourname.radaraddon.tank.TankSeatSessions.*;

/** Transient server state. A stale or stopped client cannot leave the throttle, weapons or cruise engaged. */
final class TankSeatSession {
    final ServerPlayer rider;
    final TankSeatEntity entity;
    final TankSeatBlockEntity seat;
    final BlockPos pos;
    final ServerLevel level;
    final long id;
    final int token;
    private final TankLaser laser=new TankLaser();
    private final TankSecondary secondary=new TankSecondary();
    private TankTopology rig;
    private TankDriveSolver drive;
    private VsWheelInducer controller;
    private TurretRingBlockEntity held;
    private BlockPos selectedRing,selectedGun;
    private Vec3 direction;
    private float previousYaw,speed;
    private TankInputPacket input;
    private long lastInput,lastTick=Long.MIN_VALUE,rescanAt,boostUntil,lastSelection=-100;
    private int pulses,lastSlot,primaryIdx,secondaryIdx;

    TankSeatSession(ServerPlayer player,TankSeatEntity mount,TankSeatBlockEntity block,Object ship) {
        rider=player;
        entity=mount;
        seat=block;
        pos=seat.getBlockPos().immutable();
        level=rider.serverLevel();
        id=VsPhysics.shipId(ship);
        token=level.random.nextInt(Integer.MAX_VALUE)+1;
        lastInput=level.getGameTime();
        inspect(ship,true);
    }

    void accept(TankInputPacket packet) {
        // Preserve a single designator pulse even when two aim packets arrive before the server's next tick.
        if((packet.keys()&SLEW)!=0 && direction!=null)
            direction=demand(direction,packet,rig.valid(rig.panorama));
        input=packet;
        lastInput=level.getGameTime();
        pulses|=packet.keys()&(PULSES|FIRE|SECONDARY);
    }
    private void inspect(Object ship,boolean first) {
        rig=new TankTopology(level,seat,ship,first);
        rescanAt=level.getGameTime()+(rig.gun==null && (rig.ring==null || !rig.ring.active())?5:20);
        TankDriveSolver next=new TankDriveSolver(ship==null?0:VsPhysics.inertiaMass(ship),rig.working,seat.tuning());
        next.inherit(drive);
        drive=next;
        if(held!=rig.ring) releaseRing();
    }
    private void releaseRing() {
        letGo(held);
        held=null;
    }
    boolean controls(BlockPos gun) { return held!=null && rig.mount!=null && rig.mount.getBlockPos().equals(gun); }
    void release() {
        if(controller!=null) controller.setGroundDrive(TankDriveSolver.park(rig.heading,level.getGameTime()));
        releaseRing();
        secondary.release();
        if(ExistingBlockEntities.get(level,pos)==seat) seat.powered(false);
    }

    private void move(Object ship,int keys,long now) {
        controller=ship==null?null:VsPhysics.wheelControllerIfPresent(ship);
        if(controller==null) return;
        var body=controller.lastState();
        WheelVec com=body==null?WheelVec.ZERO:body.comShip();
        speed=body==null?0:(float)body.vel().dot(body.rot().apply(rig.heading));
        var command=drive.step(keys,speed,rig.width,rig.tracks,rig.tires,rig.heading,com,now);
        if(body==null || !(rig.tires || rig.tracks)) return;
        controller.setGroundDrive(command);
        if(command.brake()<1 && (Math.abs(command.left())>.05 || Math.abs(command.right())>.05)) VsPhysics.wake(ship);
    }

    void tick() {
        long now=level.getGameTime();
        if(lastTick==now) return;
        lastTick=now;
        if(!rider.isAlive() || rider.isSpectator() || rider.hasDisconnected() || rider.serverLevel()!=level
                || entity.isRemoved() || rider.getVehicle()!=entity || seat.isRemoved() || ExistingBlockEntities.get(level,pos)!=seat
                || !VsPhysics.isLiveLevel(level) || !allowed(rider,id)) {
            close(this);
            return;
        }
        Object ship=TankFeed.carrier(level,pos);
        Vec3 world=TankTopology.center(level,pos,ship);
        if(world==null || VsPhysics.shipId(ship)!=id) {
            close(this);
            return;
        }
        entity.lastWorld=world;
        if(now>=rescanAt) inspect(ship,false);
        boolean online=input!=null && now-lastInput<=6;
        int keys=online?((input.keys()&~PULSES)|pulses):BRAKE;
        pulses=0;
        move(ship,keys,now);
        Quaterniond rotation=VsPhysics.rotation(ship);
        var n=rotation.transform(new Vector3d(rig.heading.x,0,rig.heading.z));
        Vec3 hull=new Vec3(n.x,n.y,n.z);
        Vec3 up=up(rotation);
        boolean sighted=rig.valid(rig.panorama);
        // Never route a held trigger to a second turret on destruction or loss of the first one.
        boolean hasGun=rig.operational() && (selectedRing==null || selectedRing.equals(rig.ring.getBlockPos())
                && (selectedGun==null || selectedGun.equals(rig.mount.getBlockPos())));
        boolean hasRing=hasGun || (rig.valid(rig.ring) && rig.ring.active() && !rig.ring.stowing()
                && rig.ring.part()!=null && TurretWrecks.marker(rig.ring.part())==null
                && (selectedRing==null || selectedRing.equals(rig.ring.getBlockPos())));
        ITankMainGun gun=hasGun?rig.gun:null;
        Vec3 centerLocal=hasRing && !hasGun ? rig.ring.horizontalCannonCenter() : null;
        Vec3 mount=centerLocal==null ? null : VsPhysics.pointToWorld(ship,centerLocal,false);
        Vec3 forward=mount==null ? null : VsPhysics.directionToWorld(ship,
                Vec3.directionFromRotation(0,rig.ring.sightBaseYaw()+(float)rig.ring.yaw()),false);
        boolean horizontal=forward!=null;
        if(direction==null) direction=hasGun?gun.directionWorld():horizontal?forward:hull;
        if(online) { direction=demand(direction,input,sighted); primaryIdx=input.primaryIdx(); secondaryIdx=input.secondaryIdx(); }
        Vec3 view=online?Vec3.directionFromRotation(input.viewPitch(),input.viewYaw()).normalize():direction;
        if(sighted && (now&1)==0) {
            Vec3 local=TurretFrames.directionToBuilt(level,rig.panorama.getBlockPos(),toLocal(rotation,view),1);
            rig.panorama.aim(bearing(local)-rig.panorama.getBlockState().getValue(TankStationBlock.FACING).toYRot());
        }
        Vec3 optic;
        if(hasGun) {
            double roofLift = rig.ring != null ? Math.max(0.95, rig.ring.turretRoofHeight() - 0.35) : 0.95;
            optic=gun.pivotWorld().add(up.scale(roofLift)).add(direction.scale(.85));
        } else if(horizontal) {
            optic=mount.add(up.scale(Math.max(.68,rig.ring.turretRoofHeight()+.2-centerLocal.y+rig.ring.getBlockPos().getY()))).add(forward.scale(.65));
        } else if(hasRing) {
            Vec3 ringCenter=TankTopology.center(level,rig.ring.getBlockPos(),ship);
            double roofLift = rig.ring.turretRoofHeight() + 0.45;
            optic=(ringCenter!=null?ringCenter:world).add(up.scale(roofLift)).add(direction.scale(.85));
        } else {
            optic=world.add(up);
        }
        Vec3 panorama=optic;
        if(sighted) {
            var center=TankTopology.center(level,rig.panorama.getBlockPos(),ship);
            if(center!=null) panorama=center.add(up.scale(.22)).add(view.scale(.38));
            else sighted=false;
        }
        if(hasGun) {
            var other=CannonScopeOccupancy.occupant(level,rig.mount.getBlockPos());
            if(other!=null && !other.equals(rider.getUUID())) { hasGun=false; hasRing=false; }
        }
        if(hasRing) {
            var otherRing=CannonScopeOccupancy.occupant(level,rig.ring.getBlockPos());
            if(otherRing!=null && !otherRing.equals(rider.getUUID())) { hasGun=false; hasRing=false; }
        }
        if(hasRing && (keys&SLEW)!=0 && ((keys&FREE)!=0 || sighted && (keys&CITV)!=0)) boostUntil=now+40;
        float rate=0,relative=0;
        if(hasGun) {
            var before=gun.getReloadSnapshot();
            var kind=before.chambered()==null?before.selected():before.chambered();
            laser.update(now,kind);
            double yaw=rig.ring.yaw();
            if(held==rig.ring) rate=Mth.wrapDegrees((float)(yaw-previousYaw))*20;
            previousYaw=(float)yaw;
            relative=Mth.wrapDegrees(previousYaw+gun.facing().toYRot()-entity.seatFacing().toYRot());
            Vec3 axis=compensatedBearing(direction,kind,gun.caliber(),laser.range);
            float command=ringCommand(rotation,axis,gun.facing().toYRot());
            if(Math.abs(Mth.wrapDegrees(yaw-command))<.5) boostUntil=now;
            hasGun=rig.ring.command(TurretLease.HAND,command,boostUntil>now?TurretRingBlockEntity.SLEW_MAX:drive.slew());
            hasRing=hasGun;
            if(hasGun) {
                held=rig.ring;
                selectedRing=rig.ring.getBlockPos();
                selectedGun=rig.mount.getBlockPos();
            }
        } else if(hasRing) {
            double yaw=rig.ring.yaw();
            if(held==rig.ring) rate=Mth.wrapDegrees((float)(yaw-previousYaw))*20;
            previousYaw=(float)yaw;
            float ringBaseYRot=rig.ring.sightBaseYaw();
            relative=Mth.wrapDegrees(previousYaw+ringBaseYRot-entity.seatFacing().toYRot());
            float command=ringCommand(rotation,direction,ringBaseYRot);
            if(Math.abs(Mth.wrapDegrees(yaw-command))<.5) boostUntil=now;
            hasRing=rig.ring.command(TurretLease.HAND,command,boostUntil>now?TurretRingBlockEntity.SLEW_MAX:drive.slew());
            if(hasRing) {
                held=rig.ring;
                selectedRing=rig.ring.getBlockPos();
            }
        }
        if(!hasRing) releaseRing();
        TankWeaponScan catalog=TurretWeaponCatalog.scan(level,rig,hasGun,hasRing,primaryIdx);
        TankWeaponEntry activePrim=TurretWeaponCatalog.pick(catalog.primaries(),primaryIdx);
        TankWeaponEntry activeSec=TurretWeaponCatalog.pick(catalog.secondaries(),secondaryIdx);
        TankReloadSnapshot reload=null;
        if(hasGun) {
            if((keys&LASE)!=0) {
                boolean panoramaMode=sighted && (keys&CITV)!=0;
                laser.pulse(rider,id,panoramaMode?panorama:optic,panoramaMode?view:direction,now);
            }
            lay(gun,direction,laser.range);
            if((keys&FIRE)!=0) {
                if(activePrim==null || activePrim.key().startsWith("main_gun")) {
                    gun.requestFire(rider.getUUID());
                } else if(hasRing) {
                    final String pk=activePrim.key();
                    rig.ring.fireMountedCannons(mc->pk.equals(TurretWeaponCatalog.classifyKey(mc)));
                }
            }
            reload=gun.getReloadSnapshot();
        } else if(hasRing) {
            if((keys&LASE)!=0) {
                boolean panoramaMode=sighted && (keys&CITV)!=0;
                laser.pulse(rider,id,panoramaMode?panorama:optic,panoramaMode?view:direction,now);
            }
            if((keys&FIRE)!=0) {
                if(activePrim!=null) {
                    final String pk=activePrim.key();
                    rig.ring.fireMountedCannons(mc->pk.equals(TurretWeaponCatalog.classifyKey(mc)));
                }
            }
        }
        boolean damaged=!hasRing && selectedRing!=null;
        boolean secIsRingWeapon=activeSec!=null && ("rotary_auto".equals(activeSec.key()) || "flame".equals(activeSec.key()));
        if(secIsRingWeapon && hasRing && (keys&SECONDARY)!=0) {
            final String sk=activeSec.key();
            rig.ring.fireMountedCannons(mc->sk.equals(TurretWeaponCatalog.classifyKey(mc)));
        }
        int secKeys=secIsRingWeapon?(keys&~SECONDARY):keys;
        secondary.step(rig,rider,secKeys,damaged?null:optic.add(direction.scale(laser.range>0?laser.range:TankLaser.LIMIT)),now,activeSec==null?null:activeSec.key(),hasRing);
        Vec3 muzzle=hasGun?gun.muzzleWorld():horizontal?mount:optic;
        Vec3 bore;
        if(hasGun) {
            bore=gun.directionWorld();
        } else if(horizontal) {
            bore=forward;
        } else if(hasRing) {
            double totalDeg=rig.ring.ringFacing().toYRot()+rig.ring.yaw();
            double rad=Math.toRadians(totalDeg);
            Vector3d localFwd=new Vector3d(-Math.sin(rad),0,Math.cos(rad));
            rotation.transform(localFwd);
            bore=new Vec3(localFwd.x,localFwd.y,localFwd.z).normalize();
        } else {
            bore=hull;
        }
        TankNetwork.send(rider,new TankStatePacket(token,entity.getId(),id,world,optic,panorama,muzzle,bore,
                bearing(hull),relative,rate,speed,drive.throttle(),drive.gear(),rig.left,rig.right,hasGun?gun.caliber():0,
                reload==null?0:index(reload.chambered()),reload==null?0:index(reload.selected()),reload==null?0:reload.remaining(),
                reload==null?0:(float)reload.progress(),reload==null?0:reload.reloadSeconds(),secondary.heat,laser.range,laser.lead,
                laser.sequence,damaged,reload!=null && reload.limited(),sighted,!catalog.secondaries().isEmpty(),hasRing && horizontal,
                0,rig.wheels.size(),catalog.primaries(),catalog.secondaries(),primaryIdx,secondaryIdx,catalog.loadedShell()));
    }

    private static int index(TankAmmoKind kind) { return kind==null?0:kind.ordinal()+1; }
    private static Vec3 up(Quaterniond q) {
        Vector3d v=q.transform(new Vector3d(0,1,0));
        return new Vec3(v.x,v.y,v.z);
    }
    private static Vec3 toLocal(Quaterniond q,Vec3 world) {
        Vector3d v=q.transformInverse(new Vector3d(world.x,world.y,world.z));
        return new Vec3(v.x,v.y,v.z);
    }
}
