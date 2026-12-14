package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import java.util.*;

final class EjectionSystem {
    private static final Map<UUID,EjectionSystem> JUMPS=new HashMap<>();
    private final ServerLevel level;
    private final long start;
    private EjectionSystem(ServerLevel l){level=l;start=l.getGameTime();}

    static void effects(ServerLevel level,Vec3 at,ParticleOptions kind,int count,double spread,double speed){
        for(var viewer:level.players()){
            var eye=VsPhysics.viewerPosition(viewer);
            if(eye==null || eye.distanceToSqr(at)>480*480)continue;
            level.sendParticles(viewer,kind,true,at.x,at.y,at.z,count,spread,spread,spread,speed);
        }
    }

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
        return VsPhysics.pointToWorld(s.ship,Vec3.atBottomCenterOf(s.plane.seat).add(0,.35,0),false);
    }
    private static boolean valid(ServerLevel l,Vec3 v){
        return v!=null && Double.isFinite(v.lengthSqr()) && Math.abs(v.x)<29999984 && Math.abs(v.z)<29999984
            && Math.abs(v.y)<2e7 && !VsPhysics.isShipyardBlock(l,BlockPos.containing(v));
    }
    static boolean launch(ServerPlayer p,CraftLease s,boolean auto){
        var level=p.serverLevel();
        if(!s.flightSeat || level!=s.origin || !VsPhysics.isLiveLevel(level) || JUMPS.containsKey(s.player))return false;
        boolean loaded=VsPhysics.loadedShipById(level,s.shipId)==s.ship;
        Vec3 at=loaded && s.graceUntil==0?seatPoint(s):s.lastSeatPoint;
        if(!valid(level,at))at=s.lastSeatPoint;
        if(!valid(level,at))return false;
        var box=loaded?VsPhysics.worldBounds(s.ship):null;
        var v=loaded?VsPhysics.linearVelocity(s.ship):Vec3.ZERO;
        if(!Double.isFinite(v.lengthSqr()))v=Vec3.ZERO;
        // Launch above the rendered hull even when the airframe is inverted.
        double rise=box==null?3:FlightLaw.clamp(box.maxY-at.y+1.5,2.5,48);
        Vec3 exit=at.add(0,rise,0);
        for(int i=0;i<6 && !level.noCollision(p,p.getBoundingBox().move(exit.subtract(p.position())));i++)
            exit=exit.add(0,1,0);
        p.stopRiding();
        if(p.isPassenger())return false;
        CraftSessions.ejected(p);
        p.connection.teleport(exit.x,exit.y,exit.z,p.getYRot(),0);
        VsPhysics.clearShipDrag(p);
        p.resetFallDistance();
        Vec3 drift=new Vec3(v.x,0,v.z).scale(.028);
        if(drift.lengthSqr()>1.44)drift=drift.normalize().scale(1.2);
        p.setDeltaMovement(drift.add(0,1.48,0));
        p.hurtMarked=true;
        p.connection.send(new ClientboundSetEntityMotionPacket(p));
        JUMPS.put(p.getUUID(),new EjectionSystem(level));
        p.displayClientMessage(Component.literal(auto?"§6机体重损 · 自动弹射":"§e紧急弹射 · 即将开伞"),true);
        level.playSound(null,at.x,at.y,at.z,MianbaosModernwarfareModSounds.MISSILELAUNCH.get(),SoundSource.PLAYERS,1.5f,1.35f);
        for(int i=0;i<=6;i++){
            Vec3 pos=at.lerp(exit,i/6.0);
            effects(level,pos,MianbaosModernwarfareModParticleTypes.NEWTRAILSMOKEWHITE.get(),3,.25,.06);
            effects(level,pos,ParticleTypes.FLAME,4,.18,.08);
        }
        if(loaded)try {CrashFlight.abandon(p,s,box);}
        catch(RuntimeException ex){com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[CraftFly] could not start crash effects",ex);}
        return true;
    }

    static void tick(MinecraftServer server){
        JUMPS.entrySet().removeIf(entry->{
            var jump=entry.getValue();
            var p=server.getPlayerList().getPlayer(entry.getKey());
            if(p==null || p.serverLevel()!=jump.level || !p.isAlive() || p.isPassenger() || p.isSpectator())return true;
            long age=jump.level.getGameTime()-jump.start;
            VsPhysics.clearShipDrag(p);
            p.resetFallDistance();
            if(age>3 && (p.onGround() || p.isInWater()))return true;
            if(age<=7)effects(jump.level,p.position(),MianbaosModernwarfareModParticleTypes.NEWTRAILSMOKEWHITE.get(),2,.12,.025);
            if(age<12 && (age<4 || p.getDeltaMovement().y>0))return false;
            var canopy=ParachuteEntity.deploy(jump.level,p,ParachuteEntity.DEFAULT_COLOR,ParachuteEntity.ROUND);
            if(!canopy.isAddedToWorld() || p.getVehicle()!=canopy){
                canopy.discard();
                p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING,1200,0,false,false));
            }
            return true;
        });
        CrashFlight.tick();
    }
    static void clear(){JUMPS.clear();CrashFlight.clear();}
    static void forget(UUID id){JUMPS.remove(id);}
}
