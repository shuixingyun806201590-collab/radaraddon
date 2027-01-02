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

import net.minecraft.world.level.block.entity.BlockEntity;
import com.yourname.radaraddon.rcws.DualTurretEntity;
import com.yourname.radaraddon.cannon.*;
import net.minecraft.network.chat.Component;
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
    private final BlockEntity handheld;
    private BlockPos station;
    private int primaryMask=1,secondaryMask=1;
    private boolean layoutDirty=true;
    private final TankOptics optics=new TankOptics();
    private TankMountControl mountDrive;
    private long acceptAfter;
    private double projectileSpeed=160;
    private com.yourname.radaraddon.firecontrol.MunitionLoadout reference;
    private String referenceKey="";
    private long probeAt;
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
        handheld=null;
        entity=mount;
        seat=block;
        pos=seat.getBlockPos().immutable();
        level=rider.serverLevel();
        id=VsPhysics.shipId(ship);
        token=level.random.nextInt(Integer.MAX_VALUE)+1;
        lastInput=level.getGameTime();
        inspect(ship,true);
    }

    TankSeatSession(ServerPlayer player,BlockEntity target){
        rider=player;
        entity=null;
        seat=null;
        handheld=target;
        pos=target.getBlockPos().immutable();
        level=player.serverLevel();
        Object ship=TankFeed.carrier(level,pos);
        id=VsPhysics.shipId(ship);
        token=level.random.nextInt(Integer.MAX_VALUE)+1;
        lastInput=level.getGameTime();
        inspect(ship,true);
    }

    boolean blocked(){return station==null && rig.stations.stream().anyMatch(b->CannonScopeOccupancy.occupant(level,b.getBlockPos())!=null);}
    boolean ownsStation(){return station!=null && CannonScopeOccupancy.isOccupiedBy(level,station,rider.getUUID());}

    private boolean claim(BlockEntity be){
        var p=be.getBlockPos();
        if(!rig.valid(be) || com.yourname.radaraddon.crew.CrewGun.crewHolds(level,p))return false;
        if(be instanceof TurretRingBlockEntity r && (r.stowing() || r.crewAutomatic() || TurretWrecks.marker(r.part())!=null))return false;
        if(be instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity st &&
           com.yourname.radaraddon.rcws.RcwsCrewControl.manual(st))return false;
        if(CannonScopeAim.isMount(be) && !CannonScopeAim.isAssembled(be))return false;
        var bank=rig.bank(be);
        if(bank!=null){
            for(var other:bank.mounts()){
                var at=other.getBlockPos();
                var owner=CannonScopeOccupancy.occupant(level,at);
                if(owner!=null && !owner.equals(rider.getUUID()) || !rig.valid(other)
                    || !CannonScopeAim.isAssembled(other) || com.yourname.radaraddon.crew.CrewGun.crewHolds(level,at))return false;
            }
            for(var other:bank.mounts())CannonScopeOccupancy.tryOccupy(level,other.getBlockPos(),rider.getUUID());
        }else if(!CannonScopeOccupancy.tryOccupy(level,p,rider.getUUID()))return false;
        if(be instanceof TurretRingBlockEntity r && !r.active()){
            r.assemble();
            if(!r.active()){CannonScopeOccupancy.release(level,p,rider.getUUID());return false;}
        }
        return true;
    }

    private void unlock(){
        releaseRing();
        secondary.release();
        if(mountDrive!=null){mountDrive.release(level,rider.getUUID());mountDrive=null;}
        if(station!=null)CannonScopeOccupancy.release(level,station,rider.getUUID());
        station=null;
    }

    private void select(BlockEntity next){
        unlock();
        station=next.getBlockPos().immutable();
        rig.select(next);
        if(TankTopology.rank(next)==1 || next instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity)
            mountDrive=new TankMountControl(next,rig.bank(next));
        selectedRing=selectedGun=null;
        primaryMask=secondaryMask=1;
        primaryIdx=secondaryIdx=0;
        boostUntil=0;
        layoutDirty=true;
        reference=null;
        probeAt=0;
        laser.reset();
        acceptAfter=level.getGameTime()+1;
    }

    private void cycle(){
        var current=station==null?null:ExistingBlockEntities.get(level,station);
        var next=TankSelection.next(rig.stations,current,this::claim);
        if(next==null)rider.displayClientMessage(Component.literal("没有多余空闲炮塔可以操控"),true);
        else select(next);
    }

    void accept(TankInputPacket packet) {
        // Preserve a single designator pulse even when two aim packets arrive before the server's next tick.
        if(station!=null && packet.station()!=station.asLong())return;
        if((packet.keys()&SLEW)!=0 && direction!=null)
            direction=demand(direction,packet,rig.valid(rig.panorama));
        input=packet;
        lastInput=level.getGameTime();
        pulses|=packet.keys()&(PULSES|FIRE|SECONDARY);
    }
    private void inspect(Object ship,boolean first) {
        rig=new TankTopology(level,pos,ship,false,handheld);
        if(first){
            BlockEntity preferred=handheld!=null?rig.primary(handheld):rig.ring;
            if(preferred!=null && claim(preferred))select(preferred);
            else {
                var next=TankSelection.next(rig.stations,preferred,this::claim);
                if(next!=null)select(next);
                else {
                    var busy=preferred!=null?preferred:rig.stations.isEmpty()?null:rig.stations.get(0);
                    rig.select(null);
                    if(busy!=null && CannonScopeOccupancy.occupant(level,busy.getBlockPos())!=null)
                        CannonScopeOccupancy.busy(rider,busy.getBlockPos());
                }
            }
        }else{
            BlockEntity target=station==null?null:ExistingBlockEntities.get(level,station);
            if(target==null || !rig.stations.contains(target) || !ownsStation() ||
                target instanceof TurretRingBlockEntity r && !r.active()){
                unlock();rig.select(null);
            }else if(mountDrive!=null && !mountDrive.matches(target,rig.bank(target))){
                unlock();
                if(claim(target))select(target);else rig.select(null);
            }else rig.select(target);
        }
        rescanAt=level.getGameTime()+(rig.gun==null && (rig.ring==null || !rig.ring.active())?5:20);
        TankDriveSolver next=new TankDriveSolver(ship==null?0:VsPhysics.inertiaMass(ship),rig.working,seat==null?null:seat.tuning());
        next.inherit(drive);
        drive=next;
        if(held!=rig.ring) releaseRing();
    }
    private void releaseRing() {
        if(held!=null)held.releaseAircraft(rc->false);
        letGo(held);
        held=null;
    }
    boolean controls(BlockPos gun) { return held!=null && rig.mount!=null && rig.mount.getBlockPos().equals(gun); }
    void release() {
        if(controller!=null) controller.setGroundDrive(TankDriveSolver.park(rig.heading,level.getGameTime()));
        unlock();
        if(seat!=null && ExistingBlockEntities.get(level,pos)==seat) seat.powered(false);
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
                || rider.getVehicle()!=entity
                || (entity!=null && (entity.isRemoved() || seat.isRemoved() || ExistingBlockEntities.get(level,pos)!=seat))
                || (entity==null && (handheld.isRemoved() || !ownsStation() || now-lastInput>120
                    || !ModernCannonScopeBind.isScopeItem(rider.getMainHandItem())
                    || !pos.equals(ModernCannonScopeBind.mountOf(rider.getMainHandItem()))))
                || !VsPhysics.isLiveLevel(level) || (entity!=null && !allowed(rider,id))) {
            close(this);
            return;
        }
        Object ship=TankFeed.carrier(level,pos);
        Vec3 world=TankTopology.center(level,pos,ship);
        if(world==null || VsPhysics.shipId(ship)!=id) {
            close(this);
            return;
        }
        if(entity!=null)entity.lastWorld=world;
        else if(world.distanceToSqr(rider.position())>24*24){close(this);return;}
        if(now>=rescanAt) inspect(ship,false);
        boolean online=input!=null && now-lastInput<=6;
        int keys=online?((input.keys()&~PULSES)|pulses):BRAKE;
        pulses=0;
        if(driver(this))move(ship,keys,now);
        if((keys&NEXT)!=0 && entity!=null)cycle();
        long stationId=station==null?0:station.asLong();
        boolean control=ownsStation() && online && now>=acceptAfter && input.station()==stationId;
        if(!control)keys&=~(FIRE|SECONDARY|LASE);
        if(control){
            primaryMask=input.primaryMask();secondaryMask=input.secondaryMask();
            primaryIdx=input.primaryIdx();secondaryIdx=input.secondaryIdx();
        }
        Quaterniond rotation=VsPhysics.rotation(ship);
        var n=rotation.transform(new Vector3d(rig.heading.x,0,rig.heading.z));
        Vec3 hull=new Vec3(n.x,n.y,n.z);
        Vec3 up=up(rotation);
        boolean sighted=rig.valid(rig.panorama);
        // Never route a held trigger to a second turret on destruction or loss of the first one.
        boolean hasGun=ownsStation() && rig.operational() && (selectedRing==null || selectedRing.equals(rig.ring.getBlockPos())
                && (selectedGun==null || selectedGun.equals(rig.mount.getBlockPos())));
        boolean hasRing=hasGun || (ownsStation() && rig.valid(rig.ring) && rig.ring.active() && !rig.ring.stowing()
                && rig.ring.part()!=null && TurretWrecks.marker(rig.ring.part())==null
                && (selectedRing==null || selectedRing.equals(rig.ring.getBlockPos())));
        ITankMainGun gun=hasGun?rig.gun:null;
        Vec3 centerLocal=hasRing && !hasGun ? rig.ring.horizontalCannonCenter() : null;
        Vec3 mount=centerLocal==null ? null : VsPhysics.pointToWorld(ship,centerLocal,false);
        Vec3 forward=mount==null ? null : VsPhysics.directionToWorld(ship,
                Vec3.directionFromRotation(0,rig.ring.sightBaseYaw()+(float)rig.ring.yaw()),false);
        boolean horizontal=forward!=null;
        BlockEntity independent=ownsStation() && rig.valid(rig.standalone)?rig.standalone:null;
        Vec3 separate=independent==null?null:TankTopology.center(level,station,ship);
        if(direction==null) direction=hasGun?gun.directionWorld():horizontal?forward:hull;
        if(online)direction=demand(direction,input,sighted);
        Vec3 view=online?Vec3.directionFromRotation(input.viewPitch(),input.viewYaw()).normalize():direction;
        if(sighted && (now&1)==0) {
            Vec3 local=TurretFrames.directionToBuilt(level,rig.panorama.getBlockPos(),toLocal(rotation,view),1);
            rig.panorama.aim(bearing(local)-rig.panorama.getBlockState().getValue(TankStationBlock.FACING).toYRot());
        }
        int first=TankSelection.first(primaryMask);
        TankWeaponScan catalog=TurretWeaponCatalog.scan(level,rig,hasGun,hasRing,first);
        var ref=first<0 || first>=catalog.primaries().size()?null:catalog.primaries().get(first);
        String pk=ref==null?"":ref.key();
        Vec3 centre=hasGun?gun.pivotWorld():horizontal?mount:hasRing?
                TankTopology.center(level,rig.ring.getBlockPos(),ship):separate;
        Vec3 optic=optics.choose(level,ship,rig,hasRing?rig.ring:null,independent,pk,
                centre==null?world:centre,hasGun?gun.directionWorld():horizontal?forward:direction,up);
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
        Vec3 solution=(keys&TRACK)!=0 && control?direction.yRot(-laser.lead*.001f):direction;
        float rate=0,relative=0;
        if(hasGun) {
            var before=gun.getReloadSnapshot();
            var kind=before.chambered()==null?before.selected():before.chambered();
            laser.update(now,kind);
            double yaw=rig.ring.yaw();
            if(held==rig.ring) rate=Mth.wrapDegrees((float)(yaw-previousYaw))*20;
            previousYaw=(float)yaw;
            relative=Mth.wrapDegrees(previousYaw+gun.facing().toYRot()-bearing(hull));
            Vec3 axis=compensatedBearing(solution,kind,gun.caliber(),laser.range);
            float command=ringCommand(rotation,axis,gun.facing().toYRot());
            if(Math.abs(Mth.wrapDegrees(yaw-command))<.5) boostUntil=now;
            hasGun=rig.ring.command(TurretLease.HAND,command,rig.ring.controlSpeed(boostUntil>now?90:drive.slew()));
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
            relative=Mth.wrapDegrees(previousYaw+ringBaseYRot-bearing(hull));
            float command=ringCommand(rotation,solution,ringBaseYRot);
            if(Math.abs(Mth.wrapDegrees(yaw-command))<.5) boostUntil=now;
            hasRing=rig.ring.command(TurretLease.HAND,command,rig.ring.controlSpeed(boostUntil>now?90:drive.slew()));
            if(hasRing) {
                held=rig.ring;
                selectedRing=rig.ring.getBlockPos();
            }
        }
        if(!hasRing) releaseRing();
        if(!hasGun)laser.updateExternal(now,projectileSpeed);
        if((hasRing || independent!=null) && (keys&LASE)!=0){
            boolean panoramic=sighted && (keys&CITV)!=0;
            laser.pulse(rider,id,panoramic?panorama:optic,panoramic?view:direction,now);
        }
        boolean damaged=!hasRing && independent==null && selectedRing!=null;
        Vec3 point=optic.add(solution.scale(laser.range>0?laser.range:TankLaser.LIMIT));
        Vec3 localAim=toLocal(rotation,solution);
        float elevation=(float)Math.toDegrees(Math.atan2(localAim.y,localAim.horizontalDistance()));
        if(hasRing){
            boolean a=(keys&FIRE)!=0,b=(keys&SECONDARY)!=0;
            var ring=rig.ring;
            if(!referenceKey.equals(pk) || now>=probeAt){
                referenceKey=pk;probeAt=now+10;reference=null;
                for(var rc:ring.mountedCannonsView())if(rc.entity()!=null && pk.equals(TurretWeaponCatalog.key(ring,rc))){
                    reference=com.yourname.radaraddon.firecontrol.MunitionProbe.probeFromPoce(station,rc.entity());break;
                }
                projectileSpeed=reference==null?160:Math.max(1,reference.charge()*20);
            }
            if(reference!=null && laser.range>0 && !pk.isEmpty()){
                double flight=laser.range/Math.max(.1,reference.charge());
                elevation+=Math.toDegrees(Math.atan2(-reference.gravity()*flight*(flight+1)*.5,laser.range));
            }
            boolean changed=false;
            for(var group:ring.groups()){
                String key="g/"+group.name;
                if(control && (TankSelection.has(catalog.primaries(),primaryMask,key)||TankSelection.has(catalog.secondaries(),secondaryMask,key)))
                    changed|=group.slew(elevation);
            }
            if(changed)ring.pitchChanged();
            java.util.function.Predicate<com.yourname.radaraddon.turret.RingMountedCannon> trigger=rc->{
                String key=TurretWeaponCatalog.key(ring,rc);
                return a && TankSelection.has(catalog.primaries(),primaryMask,key)
                    || b && TankSelection.has(catalog.secondaries(),secondaryMask,key);
            };
            ring.releaseAircraft(trigger);
            if(a||b)ring.fireMountedCannons(trigger);
            if(hasGun){
                var g=ring.groupAt(rig.mount.getBlockPos());
                String key=g==null?"main_gun_"+gun.caliber():"g/"+g.name;
                boolean primary=TankSelection.has(catalog.primaries(),primaryMask,key);
                boolean second=TankSelection.has(catalog.secondaries(),secondaryMask,key);
                if(primary||second)lay(gun,solution,laser.range);
                if(a && primary || b && second)gun.requestFire(rider.getUUID());
            }
        }
        TankReloadSnapshot reload=hasGun?gun.getReloadSnapshot():null;
        if(independent instanceof DualTurretEntity dual){
            float h=bearing(localAim)+180;
            float p=-elevation;
            projectileSpeed=dual.quad()?48:600;
            if(dual.quad())p=-GrenadeArc.elevation(laser.range,elevation);
            if(control && (primaryMask!=0 || !dual.quad() && secondaryMask!=0))dual.setTargetPose(dual.yaw()+Mth.wrapDegrees(h-dual.heading()),p);
            if((keys&FIRE)!=0 && primaryMask!=0){
                if(dual.quad())dual.triggerQuad();else dual.fireMg();
            }
            if((keys&SECONDARY)!=0 && secondaryMask!=0 && !dual.quad())dual.fireGl();
        }else if(independent!=null && mountDrive!=null){
            if(!control || primaryMask==0)mountDrive.idle();
            else mountDrive.drive(rider,bearing(localAim),elevation,(keys&FIRE)!=0);
        }
        if(independent instanceof com.yourname.radaraddon.rcws.RcwsStationBlockEntity && primaryMask!=0 && control){
            secondary.step(rig,rider,(keys&~SECONDARY)|((keys&FIRE)!=0 && primaryMask!=0?SECONDARY:0),point,now,"rcws",false);
        }else if(hasRing){
            secondary.command(rig,rider,keys,point,now,catalog,primaryMask,secondaryMask);
        }else secondary.step(rig,rider,keys,null,now);
        Vec3 muzzle=hasGun?gun.muzzleWorld():horizontal?mount:optic;
        Vec3 bore;
        if(independent instanceof DualTurretEntity dual){
            muzzle=ship==null?dual.shotTip():VsPhysics.pointToWorld(ship,dual.shotTip(),false);
            bore=ship==null?dual.shotAxis():VsPhysics.directionToWorld(ship,dual.shotAxis(),false);
            if(muzzle==null)muzzle=optic;
            if(bore==null)bore=direction;
        }else if(independent!=null){
            bore=direction;
        }else if(hasGun) {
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
        if(!hasGun && optics.axis!=null){
            bore=optics.axis;
            if(optics.origin!=null)muzzle=optics.origin;
        }
        if(layoutDirty){
            TankNetwork.send(rider,TankBlueprintPacket.make(token,stationId,rig));
            layoutDirty=false;
        }
        TankNetwork.send(rider,new TankStatePacket(token,entity==null?-1:entity.getId(),id,world,optic,panorama,muzzle,bore,
                bearing(hull),relative,rate,speed,drive.throttle(),drive.gear(),rig.left,rig.right,hasGun?gun.caliber():0,
                reload==null?0:index(reload.chambered()),reload==null?0:index(reload.selected()),reload==null?0:reload.remaining(),
                reload==null?0:(float)reload.progress(),reload==null?0:reload.reloadSeconds(),secondary.heat,laser.range,laser.lead,
                laser.sequence,damaged,reload!=null && reload.limited(),sighted,!catalog.secondaries().isEmpty(),hasRing && horizontal,
                0,rig.wheels.size(),catalog.primaries(),catalog.secondaries(),primaryIdx,secondaryIdx,catalog.loadedShell(),
                optics.pivot,optics.radius,mountDrive==null?optics.cooling:mountDrive.cooling()));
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
