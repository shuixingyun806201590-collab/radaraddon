package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.function.BooleanSupplier;

/** Exact factory/admission bridge. The native launcher still owns pending lids, ammo and shot receipts. */
public final class CrewArmLaunch {
    private static final ThreadLocal<CrewArmLaunchScope> ACTIVE=new ThreadLocal<>();
    private static final ThreadLocal<Entity> ADDING=new ThreadLocal<>();
    private CrewArmLaunch() {}
    public static boolean fire(ServerLevel level,BlockPos source,ServerPlayer operator,BooleanSupplier nativeFire) {
        var s=CrewArmService.get(level,source);
        if(s==null||operator==null||operator.serverLevel()!=level||!s.operator.equals(operator.getUUID())
            ||CrewGun.mountOperator(level,source)!=operator||!CrewGun.crewHolds(level,source)||ACTIVE.get()!=null||PendingPgBind.active())return false;
        CrewArmService.observe(s);if(!s.head.ready(level.getGameTime())||s.frame==null)return false;
        ACTIVE.set(new CrewArmLaunchScope(s));
        try{return nativeFire.getAsBoolean();}finally{ACTIVE.remove();}
    }
    /** Before Fleet serializes pending intent AND before it snapshots target_ship for post-add registration. */
    public static boolean prepare(ServerLevel level,BlockPos source,Entity entity) {
        var scope=ACTIVE.get();boolean stored=entity!=null&&entity.getPersistentData().contains(CrewArmCue.KEY);
        if(scope==null&&!stored)return true;
        if(!VsPhysics.isLiveLevel(level)||entity==null||entity.level()!=level||entity.isRemoved()||!AntiRadiationHelper.isArmCapable(entity)
            ||com.yourname.radaraddon.eo.OpticalWeaponService.owns(entity))return false;
        if(scope!=null) {
            if(level!=scope.level||!scope.source.equals(source)||scope.admitted!=null||scope.body!=null&&!scope.body.equals(entity.getUUID()))return false;
            scope.body=entity.getUUID();
            if(!stored)entity.getPersistentData().put(CrewArmCue.KEY,new CrewArmCue(level.dimension().location().toString(),source,scope.vehicle,
                entity.getUUID(),scope.contact,scope.seenAt,scope.axis).save());
        }
        var cue=CrewArmCue.read(entity.getPersistentData().getCompound(CrewArmCue.KEY));
        if(cue==null||!cue.valid(level.dimension().location().toString(),source,entity.getUUID(),level.getGameTime()))return false;
        MissileGuidanceSystem.releaseToBreadGps(entity);
        for(var key:new String[]{"radaraddon_gps_only","坐标模式","锁定模式",ArmSeeker.NBT_PREFER_SHIP})entity.getPersistentData().remove(key);
        // The native factory later records its current rail/tube axis; only fill an absent axis here.
        if(!entity.getPersistentData().contains(ArmSeeker.NBT_SEEK_DX))ArmSeeker.storeSeekDir(entity,cue.axis());
        return true;
    }
    /** Only this exact validated object may bypass the legacy nearby-player Join binding. */
    public static boolean admitting(Entity entity){return entity!=null&&ADDING.get()==entity;}
    public static boolean admit(ServerLevel level,BlockPos source,Entity entity,BooleanSupplier nativeAdd) {
        var scope=ACTIVE.get();boolean stored=entity!=null&&entity.getPersistentData().contains(CrewArmCue.KEY);
        if(scope==null&&!stored)return nativeAdd.getAsBoolean();
        if(ADDING.get()!=null||!prepare(level,source,entity))return false;
        var cue=CrewArmCue.read(entity.getPersistentData().getCompound(CrewArmCue.KEY));
        var measured=cue.contact();long seen=cue.seenAt();
        var current=RadiatingEmitterIndex.all(level).get(measured.emitter());
        if(current!=null) {
            var identity=new CrewArmContact(current.pos(),current.rf(),current.shipId(),current.kind().ordinal(),measured.point());
            if(!measured.same(identity))return false;
            if(level.isLoaded(current.pos())&&level.isLoaded(current.rf())&&EmitterWatch.isRadiating(level,current.pos())) {
                measured=new CrewArmContact(current.pos(),current.rf(),current.shipId(),current.kind().ordinal(),RadiatingEmitterIndex.worldPos(level,current.pos()));seen=level.getGameTime();
            }
        }
        var n=entity.getPersistentData();var axis=new Vec3(n.getDouble(ArmSeeker.NBT_SEEK_DX),n.getDouble(ArmSeeker.NBT_SEEK_DY),n.getDouble(ArmSeeker.NBT_SEEK_DZ));
        if(!inEnvelope(entity.position(),axis,measured.point()))return false;
        boolean accepted=false;ADDING.set(entity);
        try {
            accepted=nativeAdd.getAsBoolean()&&!entity.isRemoved();
            if(accepted)accepted=ArmSeeker.lockMeasured(level,entity,measured.emitter(),measured.ship(),measured.point(),(int)(level.getGameTime()-seen));
            if(accepted){entity.getPersistentData().remove(CrewArmCue.KEY);if(scope!=null)scope.admitted=entity;}
            return accepted;
        } finally {
            ADDING.remove();
            if(!accepted){MissileGuidanceSystem.releaseToBreadGps(entity);ActiveMissileIndex.remove(level,entity.getUUID());entity.discard();}
        }
    }
    static boolean inEnvelope(Vec3 origin,Vec3 axis,Vec3 point) {
        if(!CrewArmHead.finite(origin)||!CrewArmHead.finite(axis)||!CrewArmHead.finite(point)||axis.lengthSqr()<1e-10)return false;
        var to=point.subtract(origin);return to.lengthSqr()>=1&&to.lengthSqr()<=ArmPilotLock.RANGE*ArmPilotLock.RANGE
            &&to.normalize().dot(axis.normalize())>=Math.cos(Math.toRadians(ArmPilotLock.GIMBAL_DEG));
    }
}
