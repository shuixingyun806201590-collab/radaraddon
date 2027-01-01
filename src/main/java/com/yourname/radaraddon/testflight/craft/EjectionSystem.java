package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.parachute.ParachuteRegistry;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.ChatFormatting;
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
        double kg=loaded?VsPhysics.inertiaMassOrNaN(s.ship):Double.NaN;
        boolean lost=s.distress.sample(now,kg);
        int cue=s.health.sample(now,kg,loaded && s.health.canRepair(now,kg) && CraftSessions.repairReady(p,s));
        if(cue!=0)CraftSessions.repairSound(p,s,cue);
        if(s.health.destroyed() && !s.health.disabled() || lost || s.distress.recent(now) && !loaded
                && VsPhysics.shipById(s.origin,s.shipId)==null)return CraftSessions.fatal(p,s,false);
        if(loaded && s.health.recent(now) && (s.controlsLost || s.bus!=null && s.bus.isRemoved()
                && s.origin.hasChunkAt(s.bus.getBlockPos())) && CraftSessions.airborne(s))
            return CraftSessions.fatal(p,s,false);
        return false;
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
        long started=System.nanoTime();
        chair.prepare(at,v,yaw,pitch,bank);
        if(loaded)chair.airframe(s.shipId,s.ship);
        if(!level.addFreshEntity(chair))return false;
        // Never route a seat-to-seat transfer through LivingEntity.dismountVehicle. It finds
        // a standing location, potentially synchronously reading terrain under a fast VS ship.
        var previous=p.getVehicle();
        if(previous!=null)p.removeVehicle(); // still honours Forge dismount cancellation
        if(p.isPassenger() || !p.startRiding(chair,true) || p.getVehicle()!=chair){
            chair.discard();
            if(!p.isPassenger() && previous!=null && !previous.isRemoved())p.startRiding(previous,true);
            return false;
        }
        // The ordinary passenger diff can wait for another tracker tick. Pair now, after spawn
        // and before handing the view back, only for connections already tracking this chair.
        level.getChunkSource().broadcast(chair,new net.minecraft.network.protocol.game.ClientboundSetPassengersPacket(chair));
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[EscapeRide] id={} auto={} speed={} columnReady={} mountedMs={}",
            chair.getId(),auto,Math.round(v.length()),level.getChunkSource().getChunkNow(chair.chunkPosition().x,chair.chunkPosition().z)!=null,
            (System.nanoTime()-started)/1_000_000L);
        CraftSessions.ejected(p,s);
        VsPhysics.clearShipDrag(p);
        p.resetFallDistance();
        p.displayClientMessage(Component.literal(auto?"机体重损 · 自动弹射（分离后按":"座椅弹射 · 分离后按")
                .append(Component.keybind("key.jump")).append(auto?"开伞）":"开伞")
                .withStyle(auto?ChatFormatting.GOLD:ChatFormatting.YELLOW),true);
        FlightEffect.sendExcept(level,FlightEffect.LAUNCH,at,at,p);
        if(s.health.crashed())try {CrashFlight.record(p,s);}
        catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CraftFly] could not start crash effects",ex);}
        return true;
    }

}
