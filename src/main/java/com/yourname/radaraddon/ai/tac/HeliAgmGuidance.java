package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.MissileDynamics;
import com.yourname.radaraddon.MissileFlightProfiles;
import com.yourname.radaraddon.bread.entity.MissiletansheEntity;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import com.yourname.radaraddon.flight.MunitionKinematics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Only the HA-2 virtual optical AGM; existing rack/player/GA weapons retain their command path. */
public final class HeliAgmGuidance {
    private HeliAgmGuidance() {}

    public static boolean owns(Entity e) {
        if(!(e instanceof MissiletansheEntity))return false;
        var n=e.getPersistentData();
        return n.getBoolean("ai_controlled")&&n.getLong("radaraddon_host_ship")>0
                &&n.contains(OpticalWeaponService.NBT_CONTEXT)
                &&"VISIBLE".equals(n.getCompound(OpticalWeaponService.NBT_CONTEXT).getString("mode"));
    }

    /** Only accepted optical observations enter this estimate; no hidden target/world lookup. */
    public static Vec3 observedVelocity(Vec3 before,long beforeTick,Vec3 point,long now,Vec3 fallback) {
        long dt=now-beforeTick;
        if(dt==0)return fallback==null?Vec3.ZERO:fallback;
        if(before==null||point==null||dt<0||dt>20)return Vec3.ZERO;
        Vec3 v=point.subtract(before).scale(20.0/dt);
        return Double.isFinite(v.lengthSqr())&&v.lengthSqr()<=150*150?v:Vec3.ZERO;
    }

    public static Vec3 direction(Entity e,Vec3 target,Vec3 velocity) {
        Vec3 pos=MunitionKinematics.worldPos(e),v=MunitionKinematics.worldDelta(e);
        double g=MissileDynamics.availableG(e,MissileFlightProfiles.forEntity(e),v.length(),pos.distanceTo(target)<=80,true);
        TacV d=HeliAgmAim.direction(TacSense.v(pos),TacSense.v(v),TacSense.v(target),TacSense.v(velocity),g);
        return d==null?null:new Vec3(d.x,d.y,d.z);
    }
}
