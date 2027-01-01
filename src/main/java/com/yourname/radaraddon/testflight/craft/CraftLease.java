package com.yourname.radaraddon.testflight.craft;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Main-thread mutable state, with only the immutable frame published to CC's worker. */
final class CraftLease {
    final UUID player, seat;
    final PropellerEngine engine=new PropellerEngine();
    final DistressWindow distress=new DistressWindow();
    final net.minecraft.server.level.ServerLevel origin;
    final boolean flightSeat, protectedHull;
    final AirframeHealth health;
    final com.yourname.radaraddon.vehicle.wheel.AircraftLanding landing = new com.yourname.radaraddon.vehicle.wheel.AircraftLanding();
    UUID damageOwner;
    long damageSource;
    boolean controlsLost, airborne, departedInAir;
    net.minecraft.world.phys.Vec3 lastSmoke;
    long smokeAfter;
    long departedAt;
    net.minecraft.world.phys.Vec3 lastSeatPoint;
    final long shipId, token;
    final Object ship, component;
    final BlockEntity bus;
    final long born=System.nanoTime();
    final CraftActivityDeadline inputDeadline = new CraftActivityDeadline(born);
    final CraftActivityDeadline outputDeadline = new CraftActivityDeadline(born);
    volatile CraftFrame frame;
    volatile long lastOutput;
    final java.util.concurrent.atomic.AtomicBoolean queuedLua = new java.util.concurrent.atomic.AtomicBoolean();
    boolean manual, autoThrottle,automaticSeat;
    Airframe plane;
    long graceUntil;
    long lastSetting=-1, rebuildAt=Long.MAX_VALUE;
    double previousSpeed,accel;
    float gLoad=1,gStrain;
    double stallClearance;
    long nextTerrain;
    void resetLoad(){gLoad=1;gStrain=0;stallClearance=0;nextTerrain=0;}
    double pitchKey, rollKey, yawKey;
    int keys,edges,steps;
    long lastInput, lastPacketTick=Long.MIN_VALUE;
    double targetSpeed, throttle, aimYaw, aimPitch;
    final CraftRateServo pitchServo=new CraftRateServo(),rollServo=new CraftRateServo(),yawServo=new CraftRateServo();
    void resetTrim(){pitchServo.reset();rollServo.reset();yawServo.reset();}
    CraftLease(ServerPlayer p,long id,Object ship,BlockEntity bus,Object component,long token,boolean manual,double speed) {
        this.player=p.getUUID();this.seat=p.getVehicle().getUUID();this.shipId=id;this.ship=ship;
        this.bus=bus;this.component=component;this.token=token;this.manual=manual;this.autoThrottle=!manual;this.targetSpeed=speed;
        lastInput=born;
        origin=p.serverLevel();
        flightSeat=p.getVehicle() instanceof com.yourname.radaraddon.bread.entity.Seat2Entity;
        // A core destroyed in combat must not turn another pilot's asset into unclaimed wreckage.
        protectedHull=flightSeat && CrashFlight.protectedHull(origin,id,player);
        double kg=flightSeat?com.yourname.radaraddon.vs2.VsPhysics.inertiaMassOrNaN(ship):Double.NaN;
        health=flightSeat?AirframeHealth.board(id,kg):new AirframeHealth();
        if(flightSeat)distress.sample(origin.getGameTime(),kg);
        var look=p.getLookAngle();aimYaw=Math.toDegrees(Math.atan2(-look.x,look.z));
        aimPitch=Math.toDegrees(Math.asin(-CraftMix.clamp(look.y,-1,1)));
        frame=new CraftFrame(born+1500000000L,manual,0,0,0,look.x,look.y,look.z);
    }
}
