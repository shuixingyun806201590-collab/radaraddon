package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.crew.CrewWeaponTarget;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.eo.WeaponSeekerMode;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import java.util.function.BooleanSupplier;

/** Sends the chosen rack's fixed coordinate to its native projectile before Join and before delayed serialization. */
public final class CrewRackGps {
    private static final ThreadLocal<CrewRackGpsScope> ACTIVE=new ThreadLocal<>();
    private CrewRackGps() {}
    public static boolean fire(ServerLevel level,BlockPos source,ServerPlayer operator,Vec3 point,BooleanSupplier nativeFire) {
        if(!VsPhysics.isLiveLevel(level) || ACTIVE.get()!=null) return false;
        if(point==null) return nativeFire.getAsBoolean();
        if(source==null || !CrewWeaponTarget.valid(point) || operator==null
            || operator.serverLevel()!=level || !operator.isAlive() || operator.isSpectator() || PendingPgBind.active()
            || !CrewGun.crewHolds(level,source) || CrewGun.mountOperator(level,source)!=operator) return false;
        ACTIVE.set(new CrewRackGpsScope(level,source,operator,point));
        try { return nativeFire.getAsBoolean(); } finally { ACTIVE.remove(); }
    }
    /** Also used by delayed native launchers while their request is frozen; the later spawn needs no live scope. */
    public static boolean prepare(ServerLevel level,BlockPos source,Entity projectile) {
        var scope=ACTIVE.get();if(scope==null || !scope.matches(level,source)) return true;
        if(projectile==null || projectile.level()!=level || scope.admitting) return false;
        if(projectile instanceof Projectile arrow) arrow.setOwner(scope.operator);
        if(OpticalWeaponService.owns(projectile)) {
            var context=OpticalWeaponService.flightContext(projectile);
            // Never silently turn another optical contract into GPS or change its target.
            return context!=null && context.mode()==WeaponSeekerMode.GPS && scope.point.equals(context.aim());
        }
        MissileGuidanceSystem.releaseToBreadGps(projectile);
        projectile.getPersistentData().putBoolean("radaraddon_gps_only",true);
        AirbornePgBoard.applyGps(projectile,scope.point);
        if(projectile instanceof com.yourname.radaraddon.pbk.PbkBombEntity bomb) bomb.setTarget(scope.point.x,scope.point.y,scope.point.z);
        return true;
    }
    public static boolean admit(ServerLevel level,BlockPos source,Entity projectile,BooleanSupplier nativeAdd) {
        var scope=ACTIVE.get();if(scope==null || !scope.matches(level,source)) return nativeAdd.getAsBoolean();
        if(!prepare(level,source,projectile)) return false;
        scope.admitting=true;
        try { return nativeAdd.getAsBoolean(); } finally { scope.admitting=false; }
    }
}
