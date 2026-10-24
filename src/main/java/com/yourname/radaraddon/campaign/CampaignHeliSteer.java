package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.ship.HeliAirHover;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * 战役接管实体直升机时的飞法（CampaignBodies.holdsPilot），照 FighterAirPilot.heliOrbit 的直升机规矩：
 * 每 tick 给 HeliAirHover 脉冲（否则 TAOV 按前向速度把偏航打成 0，机头转不过来，只能斜着平移——10-24 实机 ch53 侧着飞）；
 * 机头没对准就原地悬停转向，对准了才前进；速度按距离收、不超过 28；升降只给小量。
 * 原来按固定翼的 CampaignSteer 飞：低速大转弯侧倾、投放后返航时竖着滚了一圈（用户 10-24）。
 * station = 到点悬停（运输机在据点中心上空）：水平几格内只调高度，不再前进。
 */
public final class CampaignHeliSteer {
    private CampaignHeliSteer(){}
    /** 机头与去向夹角的余弦低于它就先原地转（heliOrbit 用 0.90）。 */
    static final double ALIGN=.9;
    static final double CRUISE_MAX=28,CRUISE_AGL=50,STATION_R=5;

    /** Ship-local nose per hull (the ai_flight block's facing; read once, it does not change). */
    private static final java.util.Map<Long,Vec3> LOCAL_NOSE=new java.util.HashMap<>();
    /** The hull's horizontal nose in the world: along its ai_flight facing, not local +Z (the ch53 is built along X and flew sideways). */
    static Vec3 nose(ServerLevel l,Object ship,long sid){
        Vec3 local=LOCAL_NOSE.get(sid);
        if(local==null){local=TaovAirFlightBridge.flightFacing(l,ship);
            if(local!=null&&Math.abs(local.y)<.5){if(LOCAL_NOSE.size()>256)LOCAL_NOSE.clear();LOCAL_NOSE.put(sid,local);}else local=new Vec3(0,0,1);} // only a real reading is kept (the network may not be up the tick it spawns)
        Vec3 w=VS2ReflectionHelper.transformDirectionToWorld(ship,local);if(w==null)return new Vec3(0,0,1);
        double h=Math.hypot(w.x,w.z);return h<1e-6?new Vec3(0,0,1):new Vec3(w.x/h,0,w.z/h);
    }
    /** Hover-turn watchdog: how long a turn on the spot may take, then how long to fly on, and how slowly. */
    static final long TURN_LIMIT=60,FLY_ON=80;static final double TURN_SPEED=6;
    private static final java.util.Map<Long,Long> TURN_SINCE=new java.util.HashMap<>(),FLY_UNTIL=new java.util.HashMap<>();
    private static final java.util.Set<Long> STALL_LOGGED=new java.util.HashSet<>();
    static void fly(ServerLevel l,Object ship,CampaignUnit u,Vec3 goal,boolean station){
        long sid=VS2ReflectionHelper.getShipId(ship);HeliAirHover.pulse(sid);
        com.yourname.radaraddon.ai.AiHeliRotor.keep(l,ship,sid); // FighterAirPilot spins the rotor only when it flies the hull itself
        Vec3 nose=nose(l,ship,sid);
        double gy=goal.y;
        if(!station){BlockPos col=BlockPos.containing(u.pos.x,0,u.pos.z);if(l.hasChunkAt(col))gy=Math.max(gy,l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col.getX(),col.getZ())+CRUISE_AGL);
            gy=Math.max(gy,com.yourname.radaraddon.ai.AiAltitude.floorAhead(l,u.pos.x,u.pos.z,nose.x,nose.z,nose.x,nose.z)+CRUISE_AGL);} // en route: over the ground here and ahead (heliOrbit's floorAhead), not into a ridge
        double dy=Math.max(-.4,Math.min(.5,(gy-u.pos.y)*.04));
        double fx=goal.x-u.pos.x,fz=goal.z-u.pos.z,hd=Math.hypot(fx,fz);
        if(hd<(station?STATION_R:30)){TaovAirFlightBridge.tickTakeover(l,ship,nose.x,dy,nose.z,0);return;} // over the spot: hold, settle to the height (and no spinning on a point)
        fx/=Math.max(1e-6,hd);fz/=Math.max(1e-6,hd);
        double dot=nose.x*fx+nose.z*fz;
        long now=l.getGameTime();
        if(dot<ALIGN&&now>=FLY_UNTIL.getOrDefault(sid,0L)){ // turn on the spot first
            Long started=TURN_SINCE.get(sid);if(started==null){if(TURN_SINCE.size()>256){TURN_SINCE.clear();FLY_UNTIL.clear();}TURN_SINCE.put(sid,now);started=now;}long since=started;
            if(now-since<TURN_LIMIT){
                double diff=Math.toDegrees(Math.atan2(fx,fz))-Math.toDegrees(Math.atan2(nose.x,nose.z));diff=((diff%360)+540)%360-180; // same sign convention as heliOrbit
                TaovAirFlightBridge.tickHoverYaw(l,ship,Math.copySign(Math.min(1,Math.abs(diff)/18),diff));return;}
            // Still not lined up after TURN_LIMIT: the hover turn is not getting there (TAOV not yawing it, or the nose read the wrong way).
            // 10-24: the transport and the slot helicopters turned on the spot 3 km out for minutes, nothing reached the node. Fly on
            // instead for a while (TAOV turns it as it goes, slowly), then try the hover turn again.
            if(STALL_LOGGED.add(sid))com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Campaign heli {} ship {}: hover turn stalled (nose {}, {} to goal, dot {}); flying on",
                    u.blueprint,sid,String.format(java.util.Locale.ROOT,"%.2f,%.2f",nose.x,nose.z),String.format(java.util.Locale.ROOT,"%.2f,%.2f",fx,fz),String.format(java.util.Locale.ROOT,"%.2f",dot));
            FLY_UNTIL.put(sid,now+FLY_ON);TURN_SINCE.remove(sid);
        }
        if(dot>=ALIGN)TURN_SINCE.remove(sid);
        double speed=station?Math.max(1.5,Math.min(22,hd/5)):Math.max(4,Math.min(CRUISE_MAX,hd/8));
        if(dot<ALIGN)speed=Math.min(speed,TURN_SPEED); // flying on while still turning: slowly
        TaovAirFlightBridge.tickTakeover(l,ship,fx,dy,fz,speed);
    }
}
