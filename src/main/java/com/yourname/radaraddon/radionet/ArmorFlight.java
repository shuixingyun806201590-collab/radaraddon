package com.yourname.radaraddon.radionet;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.ai.tac.GaDropOrder;
import com.yourname.radaraddon.ai.tac.GaDropRun;
import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.compat.taov.TaovPilotOwner;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Empty IL-76 only. Pose corrections are restricted to staging, never during flight. */
final class ArmorFlight {
    private ArmorFlight() {}

    static boolean prepare(ServerLevel l,AirdropSortie s,Object ship,long now) {
        if ((now-s.startTick)%5==0) AiFarKeep.touch(l,ship,s.shipId,null);
        double course=Math.toRadians(s.headingDeg);
        boolean control=TaovAirFlightBridge.tickTakeover(l,ship,TaovPilotOwner.PROGRAM,
                Math.sin(course),0.0,Math.cos(course),0);
        Vec3 pos=VsPhysics.worldPos(ship), nose=TaovAirFlightBridge.noseWorld(l,ship);
        if (pos==null || nose==null || nose.horizontalDistanceSqr()<0.25) return false;
        double error=GaDropRun.stagingYaw(course,nose.x,nose.z);
        if (now-s.startTick>=5 && now>=s.nextAlign && Math.abs(error)>Math.toRadians(5)) {
            s.nextAlign=now+15;
            boolean set=VsPhysics.teleportPose(l,ship,pos,VsPhysics.rotation(ship).rotateLocalY(error));
            RadarAddonMod.LOGGER.info("[ArmorDrop] {} staging pos={} course={} correction={} set={} control={}",
                    s.shipId,pos,s.headingDeg,Math.toDegrees(error),set,control);
            return false;
        }
        return control && Math.abs(error)<=Math.toRadians(5) && now>=s.nextAlign-10;
    }

    // Read whole chunk tops under the fuselage and both wings, without requesting terrain.
    // For unknown columns the build ceiling bounds even an ungenerated ridge.
    private static double floor(ServerLevel l,double x,double z) {
        int bx=net.minecraft.util.Mth.floor(x),bz=net.minecraft.util.Mth.floor(z);
        var chunk=l.getChunkSource().getChunkNow(bx>>4,bz>>4);
        double top=chunk==null ? Double.NaN : chunk.getHighestSectionPosition()+16;
        return GaDropRun.clearance(top,l.getMaxBuildHeight());
    }

    static double routeHeight(ServerLevel l, Vec3 start, Vec3 dir, Vec3 target) {
        double high=target.y+115;
        for (int d=-48;d<=AirdropCatalog.SPAWN_DIST+64;d+=12) {
            for (int side=-48;side<=48;side+=12) {
                high=Math.max(high,floor(l,start.x+dir.x*d+dir.z*side,start.z+dir.z*d-dir.x*side));
                if (high>=l.getMaxBuildHeight()+90) return high;
            }
        }
        return high;
    }

    static boolean track(ServerLevel l,AirdropSortie s,GaDropOrder o,Object ship,long now) {
        if (s.offShipAt>=0 || now%10!=0) return true;
        Vec3 pos=VsPhysics.worldPos(ship), v=VsPhysics.linearVelocity(ship);
        if (pos==null) { s.failure="无法读取运输机位置"; return false; }
        double dx=s.point.x-pos.x,dz=s.point.z-pos.z,range=Math.hypot(dx,dz);
        double heading=v.horizontalDistanceSqr()>25?Math.atan2(v.x,v.z):o.heading;
        double x=Math.sin(heading),z=Math.cos(heading);
        double high=s.routeHeight;
        for (int d=0;d<=720;d+=60) for (int side=-32;side<=32;side+=32)
            high=Math.max(high,floor(l,pos.x+d*x+side*z,pos.z+d*z-side*x));
        o.terrainFloor=high;
        if (s.motionAnchor==null || Math.hypot(pos.x-s.motionAnchor.x,pos.z-s.motionAnchor.z)>24) {
            s.motionAnchor=pos;
            s.lastMotion=now;
        }
        if (now>=s.nextReport || o.phase!=s.lastPhase) {
            s.nextReport=now+200;
            s.lastPhase=o.phase;
            String phase=o.phase==GaDropRun.RUN?"投放航段":o.phase==GaDropRun.EGRESS?"脱离":o.leg==1?"返场":"进场";
            RadarAddonMod.LOGGER.info("[ArmorDrop] {} {} pass={} pos={} distance={} velocity={} nose={} floor={} control={} age={} static={} result={}",
                s.shipId,phase,o.passes,pos,Math.round(range),v,TaovAirFlightBridge.noseWorld(l,ship),high,o.steering,
                now-o.lastSteerTick,VsPhysics.isStaticNow(ship),s.failure);
            var p=l.getPlayerByUUID(s.owner);
            if (p!=null) p.displayClientMessage(Component.literal("IL-76 "+phase+" · 距投放点 "+Math.round(range)+" 米 · "+Math.round(v.horizontalDistance())+" m/s"
                    +(o.phase==GaDropRun.EGRESS?" · "+s.failure:"")),true);
        }
        if (now-s.lastMotion>600) {
            s.failure=o.steering && now-o.lastSteerTick<10?"运输机连续 30 秒未前进":"运输机飞控未响应";
            return false;
        }
        if (o.passes==1 && now-s.startTick>2400 && o.phase==GaDropRun.INBOUND) {
            s.failure="超过 120 秒未进入投放航段";
            return false;
        }
        return true;
    }
}
