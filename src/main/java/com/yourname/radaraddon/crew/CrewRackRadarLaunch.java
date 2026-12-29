package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.ir.IrSeekerFlight;
import com.yourname.radaraddon.radar.AirTargetCheck;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.function.BooleanSupplier;

/** Crew radar handoff for legacy radar AAM/VLS racks. The native seeker remains the flight owner. */
public final class CrewRackRadarLaunch {
    public static final int NONE=0,AIR=1,SAM=2;
    private static final ThreadLocal<CrewRackRadarScope> ACTIVE=new ThreadLocal<>();
    private CrewRackRadarLaunch() {}
    public static boolean ready(ServerLevel level,Object ship,int role) {
        if(!VsPhysics.isLiveLevel(level)) return false;
        if(role==NONE || !CrewRadar.equipped(level,ship)) return true;
        var s=CrewRadar.locked(level,VsPhysics.shipId(ship));
        return s!=null && (role!=AIR || AirTargetCheck.isAir(level,s.memory.locked()));
    }
    public static boolean fire(ServerLevel level,Object ship,BlockPos source,ServerPlayer operator,int role,BooleanSupplier nativeFire) {
        if(!VsPhysics.isLiveLevel(level) || ACTIVE.get()!=null) return false;
        if(role==NONE || !CrewRadar.equipped(level,ship)) return nativeFire.getAsBoolean();
        if(ship==null || source==null || operator==null || operator.serverLevel()!=level || !operator.isAlive() || operator.isSpectator()
            || !CrewGun.crewHolds(level,source) || CrewGun.mountOperator(level,source)!=operator || PendingPgBind.active()) return false;
        long id=VsPhysics.shipId(ship);var session=CrewRadar.locked(level,id);
        if(session==null || role==AIR && !AirTargetCheck.isAir(level,session.memory.locked())) return false;
        ACTIVE.set(new CrewRackRadarScope(level,source,operator,id,role,session));
        try { return nativeFire.getAsBoolean(); } finally { ACTIVE.remove(); }
    }
    private static boolean prepare(CrewRackRadarScope scope,Entity entity) {
        if(entity==null || entity.level()!=scope.level || scope.admitting || OpticalWeaponService.owns(entity) || IrSeekerFlight.owns(entity)) return false;
        if(entity.getPersistentData().getBoolean(LaserSpotGuidance.NBT_FROM_POD)
            || entity.getPersistentData().getBoolean(LaserSpotGuidance.NBT_MANUAL)) return false;
        var kind=AamKind.fromEntity(entity);
        boolean physical=scope.role==SAM?kind==AamKind.VLS_SAM:
            kind==AamKind.SARH_FOX1 || kind==AamKind.ARH_FOX3_MED
                || kind==AamKind.ARH_FOX3_MED_2 || kind==AamKind.ARH_FOX3_FAR;
        if(!physical || !CrewRadarLaunch.matches(CrewRadar.locked(scope.level,scope.vehicle),scope.cue,scope.target,scope.level.getGameTime())
            || AirTargetCheck.rejects(scope.level,entity,scope.target)) return false;
        // Remove an old launcher/channel target before Join can enroll the wrong track.
        MissileGuidanceSystem.releaseToBreadGps(entity);
        CrewRadarLaunch.applyCue(entity,scope.cue);
        if(entity instanceof Projectile projectile) projectile.setOwner(scope.operator);
        return true;
    }
    public static boolean admit(ServerLevel level,BlockPos source,Entity entity,BooleanSupplier nativeAdd) {
        var scope=ACTIVE.get();if(scope==null || !scope.matches(level,source)) return nativeAdd.getAsBoolean();
        if(!prepare(scope,entity)) return false;
        boolean accepted=false;scope.admitting=true;
        try {
            accepted=nativeAdd.getAsBoolean();
            if(accepted && !OpticalWeaponService.owns(entity) && !IrSeekerFlight.owns(entity)
                && !entity.getPersistentData().getBoolean(LaserSpotGuidance.NBT_FROM_POD)
                && !entity.getPersistentData().getBoolean(LaserSpotGuidance.NBT_MANUAL)) {
                // No nearest-player/radar search. Register only the native accepted object, with the frozen antenna/target.
                WeaponAssignment.assign(level,entity,new WeaponLockHit(scope.target,
                    GuidanceMode.fromString(entity.getPersistentData().getString("radaraddon_guidance")),null,false,
                    TrackFileSource.TRACKING_RADAR,scope.sensor));
                MissileGuidanceSystem.register(entity,scope.target);
            }
            return accepted;
        } finally {
            scope.admitting=false;
            if(!accepted) {
                // A later Forge listener may reject after the native Join listener has enrolled it.
                MissileGuidanceSystem.releaseToBreadGps(entity);
                com.yourname.radaraddon.ActiveMissileIndex.remove(level,entity.getUUID());
            }
        }
    }
}
