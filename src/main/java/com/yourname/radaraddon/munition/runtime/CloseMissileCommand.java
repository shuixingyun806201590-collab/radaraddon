package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.flight.FlightCommand;
import com.yourname.radaraddon.flight.MunitionState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Kind 3 only. The seeker publishes a world direction; {@link #observe} is the only writer of
 * {@code command.guidance}. Ignition stays on the command throttle, not a second steer path.
 */
public final class CloseMissileCommand {
    public static final int KIND = 3;

    private CloseMissileCommand() {}

    public static boolean owns(Entity missile) {
        MunitionRecord record = MunitionRuntime.live(missile);
        return record != null && record.kind == KIND;
    }

    /** Latest seeker direction. Does not change velocity or the command. */
    public static void offer(Entity missile, Vec3 desiredDirection) {
        if(com.yourname.radaraddon.eo.OpticalWeaponService.owns(missile))return;
        MunitionRecord record=MunitionRuntime.live(missile);
        if(record==null || record.kind!=KIND || record.representation!=missile || !(missile.level() instanceof ServerLevel level))return;
        if(desiredDirection==null || desiredDirection.lengthSqr()<1e-12 || !Double.isFinite(desiredDirection.x)
                || !Double.isFinite(desiredDirection.y) || !Double.isFinite(desiredDirection.z)) {
            record.seekerObservation.clear(); record.command.guidance.clear(); record.seekerTick=Long.MIN_VALUE;
            return;
        }
        record.seekerObservation.set(desiredDirection.x,desiredDirection.y,desiredDirection.z,true,Math.PI,0);
        record.seekerTick=level.getGameTime();
    }

    public static void forget(UUID id) {
        // Observations belong to records; removal/unload cannot leak a static UUID map.
    }

    public static void clear() {}

    /** Motor request only. Surfaces stay with the kernel autopilot. */
    public static void arm(MunitionRecord record) {
        if (record == null || record.kind != KIND) return;
        Entity entity = record.representation;
        boolean motor = entity == null || (!AamDropSafe.inFreefall(entity) && !AamDropSafe.isDud(entity));
        boolean was = record.command.ignitionRequested;
        record.command.ignitionRequested = motor;
        record.command.throttle = motor ? 1.0 : 0.0;
        if(!motor)record.command.guidance.clear();
        record.command.bodyForceX = 0;
        record.command.bodyForceY = 0;
        record.command.bodyForceZ = 0;
        record.command.bodyTorqueX = 0;
        record.command.bodyTorqueY = 0;
        record.command.bodyTorqueZ = 0;
        // #region agent log
        if(was!=motor)
            com.yourname.radaraddon.deadlystrike.DsNdjson.log("C","CloseMissileCommand.arm","motor",
                "{\"on\":"+motor+"}");
        // #endregion
    }

    /** Scheduled by the runtime. Writes the guidance observation and nothing else. */
    public static void observe(ServerLevel level, Entity entity, MunitionState state, FlightCommand command) {
        if (!owns(entity) || state == null || command == null) return;
        boolean motor = !AamDropSafe.inFreefall(entity) && !AamDropSafe.isDud(entity);
        if(motor)com.yourname.radaraddon.MissileGuidanceSystem.refreshLogicalSeeker(level,entity);
        MunitionRecord record=MunitionRuntime.live(entity);
        if(level.getGameTime()%20L==0) {
            com.yourname.radaraddon.guidance.aam.IrShotTrace.noteEntity(entity, "guide",
                    motor && record != null && record.seekerObservation.active ? "steer" : "hold");
            // #region agent log
            com.yourname.radaraddon.deadlystrike.DsNdjson.log("C","CloseMissileCommand.observe","seeker",
                "{\"motor\":"+motor+",\"active\":"+(record!=null&&record.seekerObservation.active)
                +",\"dud\":"+AamDropSafe.isDud(entity)+",\"freefall\":"+AamDropSafe.inFreefall(entity)+"}");
            // #endregion
        }
        if(!motor || record==null || !record.seekerObservation.active || record.seekerTick==Long.MIN_VALUE)return;
        long age=level.getGameTime()-record.seekerTick;
        if(age<0 || age>=5)return;
        var aim=record.seekerObservation;
        command.guidance.set(aim.x,aim.y,aim.z,true,Math.PI,state.elapsedSeconds+(5-age)*.05);
    }

    /** Ground contact before ignition is a dud, never a delayed explosion once the safety time expires. */
    public static boolean coldContact(MunitionRecord record) {
        if(record.kind!=KIND || record.state.enginePhase!=MunitionState.ENGINE_UNIGNITED
                || !AamDropSafe.isDropTagged(record.representation))return false;
        if(!AamDropSafe.isDud(record.representation)) {
            AamDropSafe.becomeDud(record.representation);
            // #region agent log
            com.yourname.radaraddon.deadlystrike.DsNdjson.log("C","CloseMissileCommand.coldContact","dud","{\"kind\":3}");
            // #endregion
        }
        freezeDud(record); return true;
    }
    public static boolean dud(MunitionRecord record) {
        return record.kind==KIND && AamDropSafe.isDud(record.representation);
    }
    public static void freezeDud(MunitionRecord record) {
        record.state.velocityX=record.state.velocityY=record.state.velocityZ=0;
        record.state.angularVelocityX=record.state.angularVelocityY=record.state.angularVelocityZ=0;
        record.state.surfaceX=record.state.surfaceY=record.state.surfaceZ=0;
        record.command.ignitionRequested=false; record.command.throttle=0;
        record.command.guidance.clear(); record.seekerObservation.clear(); record.seekerTick=Long.MIN_VALUE;
        record.pendingImpact=false; record.impact=null; record.impactEntity=null; record.contact=null; record.waitingTerrain=false;
    }
}
