package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.farshell.FarTargets;
import com.yourname.radaraddon.turret.TurretHits;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One range pulse at a time. Sample at emission and expose slant range and lead three ticks later. */
final class TankLaser {
    static final double LIMIT=1200;
    static final int DELAY=3;
    private double pendingRange,pendingCross;
    private long ready=Long.MAX_VALUE;
    float range,lead;
    int sequence;

    void pulse(ServerPlayer player,long own,Vec3 from,Vec3 look,long now) {
        if(ready!=Long.MAX_VALUE) return;
        ServerLevel level=player.serverLevel();
        Vec3 end=from.add(look.scale(LIMIT+1e-6));
        var hit=WorldShipRayClip.clip(level,from,end,own);
        Vec3 velocity=Vec3.ZERO,point=null;
        if(hit!=null && !hit.miss()) {
            point=end=hit.location();
            if(hit.shipId()>0) velocity=VsPhysics.pointVelocity(VsPhysics.loadedShipById(level,hit.shipId()),point);
        }
        var turret=TurretHits.first(level,from,end,own);
        if(turret!=null) {
            point=end=turret.point();
            velocity=VsPhysics.pointVelocity(VsPhysics.shipAt(level,turret.builtPos()),point);
        }
        // Only visible surfaces in front of the first world/hull hit are eligible.
        var distant=FarTargets.get(level,FarTargets.pick(level,from,end));
        if(distant!=null) {
            double t=distant.entry(from,end);
            if(t>0 && t<=1) {
                point=end=from.lerp(end,t);
                velocity=distant.velocity.scale(20);
            }
        }
        for(var entity:level.getEntitiesOfClass(LivingEntity.class,new AABB(from,end).inflate(.2),
                e->e!=player && e.isAlive() && !e.isSpectator() && !e.isPassengerOfSameVehicle(player))) {
            var intercept=entity.getBoundingBox().clip(from,end);
            if(intercept.isPresent()) {
                point=end=intercept.get();
                velocity=entity.getDeltaMovement().scale(20);
            }
        }
        Vec3 right=new Vec3(-look.z,0,look.x).normalize();
        store(point==null?-1:from.distanceTo(point),velocity==null?0:velocity.dot(right),now);
    }
    void store(double distance,double cross,long tick) {
        pendingRange=distance>0 && distance<=LIMIT+1e-6?Math.min(distance,LIMIT):-1;
        pendingCross=pendingRange>0 && Double.isFinite(cross)?cross:0;
        ready=tick+DELAY;
    }
    void reset(){range=lead=0;ready=Long.MAX_VALUE;sequence++;}
    void updateExternal(long now,double speedMps){
        if(now<ready)return;
        ready=Long.MAX_VALUE;
        sequence++;
        range=(float)pendingRange;
        lead=range>0?(float)(1000*Math.atan2(pendingCross,Math.max(1,speedMps))):0;
    }
    void update(long now,TankAmmoKind kind) {
        if(now<ready) return;
        ready=Long.MAX_VALUE;
        sequence++;
        range=(float)pendingRange;
        double speed=kind.speed(), gain=range/speed, drag=1-TankFlight.DRAG;
        double flight=kind==TankAmmoKind.ATGM?gain+TankFlight.IGNITION*.5:Math.log1p(-drag*gain)/Math.log(TankFlight.DRAG);
        lead=range>0?(float)(1000*Math.atan2(pendingCross*flight/20,range)):0;
    }
}
