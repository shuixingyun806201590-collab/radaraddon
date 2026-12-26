package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Real station bridge; no ammo copies, fake shots or globally selected target. */
public final class RcwsCrewControl {
    private RcwsCrewControl() {}
    public static boolean manual(RcwsStationBlockEntity station) {
        if(!(station.getLevel() instanceof ServerLevel level) || !VsPhysics.isLiveLevel(level) || level.getServer()==null) return false;
        for(var player:level.getServer().getPlayerList().getPlayers())
            if(player.isAlive() && player.containerMenu instanceof RcwsStationMenu menu && menu.controls(station)) return true;
        return false;
    }
    public static void begin(RcwsStationBlockEntity station,ServerLevel level) {
        station.clearLock();station.setLead(0,0);station.resetCrewAim();
        if(station.lasing()) station.toggleLaser(level);
    }
    public static void service(RcwsStationBlockEntity station) { station.serviceAim();station.serviceSync(); }
    public static void end(RcwsStationBlockEntity station,ServerLevel level) {
        station.clearLock();station.resetCrewAim();
        if(station.lasing()) station.toggleLaser(level);
    }
    public static boolean aim(RcwsStationBlockEntity station,ServerLevel level,Vec3 point,long tick) {
        return aim(station,level,point,tick,RcwsCrewServo.YAW_PER_TICK * 20);
    }
    public static boolean aim(RcwsStationBlockEntity station,ServerLevel level,Vec3 point,long tick,float yawDps) {
        if(point==null || !Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)) return false;
        // A genuine station lock owns its tracking direction; mouse aim must not replace it with an omniscient target.
        Vec3 lock=station.crewLockPoint(level);
        if(lock!=null) { station.serviceAim();return true; }
        Vec3 from=station.worldMuzzle();if(from==null) return false;
        Vec3 d=point.subtract(from);if(d.lengthSqr()<1e-8) return false;
        var desired=RcwsAimSolver.mount(new RcwsBallistics.Vec3d(d.x,d.y,d.z),station.stationFrame(level),station.yaw(),
            station.pitchFloor(),station.pitchCeil(),0,0);
        if(desired==null || !station.claimCrewAimTick(tick)) return false;
        var step=RcwsCrewServo.step(station.yaw(),station.pitch(),desired[0],desired[1],station.pitchFloor(),station.pitchCeil(),yawDps);
        if(step==null) return false;
        // Feed the limited direction back into the original stabiliser so a subsequent service tick cannot snap to an old command.
        var world=RcwsAimSolver.worldLook(step[0],step[1],station.stationFrame(level));
        if(world==null) return false;
        var angles=RcwsMountPose.yawPitch(new Vec3(world.x(),world.y(),world.z()));
        station.aimWorld(level,angles[0],angles[1],false);return true;
    }
}
