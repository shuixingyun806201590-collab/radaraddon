package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.flight.FlightGuidance;
import com.yourname.radaraddon.guidance.GuidanceAuthority;
import com.yourname.radaraddon.guidance.JdamGpsSteer;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** G2 observation adapter, opt-in through registration. All movement is left to FlightKernel. */
public final class GlideBombGuidance {
    private GlideBombGuidance() {}
    public static void observe(ServerLevel level,Entity bomb,com.yourname.radaraddon.flight.MunitionState state,
            com.yourname.radaraddon.flight.FlightCommand command) {
        FlightGuidance out=command.guidance;
        out.clear();
        String src="none";
        if(!VS2ReflectionHelper.isLiveMinecraftLevel(level) || bomb==null || BombDropSafe.suppressGuidance(bomb)) src="blocked";
        else {
            var tag=bomb.getPersistentData();
            double expires=state.elapsedSeconds+.25;
            // A manual command owns the observation even if its direction is invalid; no GPS fallback.
            if(tag.getBoolean(LaserSpotGuidance.NBT_MANUAL)) {
                double x=tag.getDouble(LaserSpotGuidance.NBT_MANUAL_DX),y=tag.getDouble(LaserSpotGuidance.NBT_MANUAL_DY),z=tag.getDouble(LaserSpotGuidance.NBT_MANUAL_DZ);
                src="manual-empty";
                if(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&x*x+y*y+z*z>1e-6) {
                    out.set(x,y,z,true,Math.PI,expires);
                    src="manual";
                }
            } else {
                Vec3 laser=LaserSpotGuidance.resolveLaserPoint(level,bomb);
                if(laser!=null && Double.isFinite(laser.x)&&Double.isFinite(laser.y)&&Double.isFinite(laser.z)) {
                    out.set(laser.x,laser.y,laser.z,false,Math.PI,expires);
                    src="laser";
                } else if(GuidanceAuthority.shouldSkipBreadHoming(bomb) || !JdamGpsSteer.coordMode(bomb)) src="no-gps";
                else if(!tag.contains("target_x") || !tag.contains("target_y") || !tag.contains("target_z")) src="gps-missing";
                else {
                    double x=tag.getDouble("target_x"),y=tag.getDouble("target_y"),z=tag.getDouble("target_z");
                    src="gps-bad";
                    if(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)) {
                        out.set(x,y,z,false,Math.PI/2,Double.MAX_VALUE);
                        src="gps";
                    }
                }
            }
        }
        // #region agent log
        if(state!=null && ((int)Math.floor(state.elapsedSeconds*20.0))%20==0)
            com.yourname.radaraddon.deadlystrike.DsNdjson.log("B","GlideBombGuidance.observe",src,"{}");
        // #endregion
    }
}
