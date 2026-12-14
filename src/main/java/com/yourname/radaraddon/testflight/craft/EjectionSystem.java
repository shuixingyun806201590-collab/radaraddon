package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.parachute.ParachuteRegistry;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

final class EjectionSystem {
    // Check damage before normal lease teardown. An impact may already have removed the seat block.
    static boolean emergency(ServerPlayer p,CraftLease s){
        if(p==null || !p.isAlive() || p.isSpectator() || p.serverLevel()!=s.origin || !s.flightSeat)return false;
        var vehicle=p.getVehicle();
        if(vehicle!=null && !vehicle.getUUID().equals(s.seat))return false;
        long now=s.origin.getGameTime();
        boolean loaded=VsPhysics.loadedShipById(s.origin,s.shipId)==s.ship;
        if(loaded && (s.graceUntil==0 || s.lastSeatPoint==null)){
            var at=seatPoint(s);
            if(valid(s.origin,at))s.lastSeatPoint=at;
        }
        boolean lost=s.distress.sample(now,loaded?VsPhysics.inertiaMassOrNaN(s.ship):Double.NaN);
        if(!lost && !(s.distress.recent(now) && !loaded
                && VsPhysics.shipById(s.origin,s.shipId)==null))return false;
        return launch(p,s,true);
    }

    private static Vec3 seatPoint(CraftLease s){
        return VsPhysics.pointToWorld(s.ship,Vec3.atBottomCenterOf(s.plane.seat).add(0,.05,0),false);
    }
    private static boolean valid(ServerLevel l,Vec3 v){
        return v!=null && Double.isFinite(v.lengthSqr()) && Math.abs(v.x)<29999984 && Math.abs(v.z)<29999984
            && Math.abs(v.y)<2e7 && !VsPhysics.isShipyardBlock(l,BlockPos.containing(v));
    }
    static boolean launch(ServerPlayer p,CraftLease s,boolean auto){
        var level=p.serverLevel();
        if(!s.flightSeat || level!=s.origin || !VsPhysics.isLiveLevel(level))return false;
        boolean loaded=VsPhysics.loadedShipById(level,s.shipId)==s.ship;
        Vec3 at=loaded && s.graceUntil==0?seatPoint(s):s.lastSeatPoint;
        if(!valid(level,at))at=s.lastSeatPoint;
        if(!valid(level,at))return false;
        var box=loaded?VsPhysics.worldBounds(s.ship):null;
        var v=loaded?VsPhysics.linearVelocity(s.ship):Vec3.ZERO;
        if(!Double.isFinite(v.lengthSqr()))v=Vec3.ZERO;
        var chair=ParachuteRegistry.ESCAPE_SEAT.get().create(level);
        if(chair==null)return false;
        float yaw=p.getYRot(),pitch=0,bank=0;
        if(loaded && VsPhysics.testFlightRotation(s.ship)!=null){
            var q=s.plane.orientation(s.ship);
            var forward=q.transform(new Vector3d(0,0,1));
            var side=q.transform(new Vector3d(1,0,0));
            var up=q.transform(new Vector3d(0,1,0));
            yaw=(float)Math.toDegrees(Math.atan2(-forward.x,forward.z));
            pitch=(float)Math.toDegrees(Math.asin(FlightLaw.clamp(-forward.y,-1,1)));
            bank=(float)Math.toDegrees(Math.atan2(side.y,up.y));
        }
        chair.prepare(at,v,yaw,pitch,bank);
        if(!level.addFreshEntity(chair))return false;
        if(!p.startRiding(chair,true) || p.getVehicle()!=chair){
            chair.discard();
            return false;
        }
        chair.positionRider(p);
        CraftSessions.ejected(p);
        VsPhysics.clearShipDrag(p);
        p.resetFallDistance();
        p.displayClientMessage(Component.literal(auto?"§6机体重损 · 自动弹射":"§e座椅弹射 · 自动开伞"),true);
        FlightEffect.send(level,FlightEffect.LAUNCH,at,at);
        if(loaded)try {CrashFlight.abandon(p,s,box);}
        catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CraftFly] could not start crash effects",ex);}
        return true;
    }

}
