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

    /**
     * The hull's horizontal nose in the world as TAOV flies it: ship-local +Z, whatever its ai_flight block faces. It was read from the
     * ai_flight facing for the ch53 (built along X, facing east), but TAOV still flies that hull along its Z: steering by the facing made
     * the hover turn and TAOV pull 90 degrees apart (10-24 log: "hover turn stalled ... dot -0.97" after 3 s, flying sideways). The ch53
     * blueprint is now turned to the common layout (fuselage along Z, nose +Z, jets facing the nose: tools/ai/rotate_ai_blueprint.py).
     */
    static Vec3 nose(ServerLevel l,Object ship,long sid){
        Vec3 w=VS2ReflectionHelper.transformDirectionToWorld(ship,new Vec3(0,0,1));if(w==null)return new Vec3(0,0,1);
        double h=Math.hypot(w.x,w.z);return h<1e-6?new Vec3(0,0,1):new Vec3(w.x/h,0,w.z/h);
    }
    /** Hover-turn watchdog: how long a turn on the spot may take, then how long to fly on, and how slowly. */
    static final long TURN_LIMIT=60,FLY_ON=80;static final double TURN_SPEED=6;
    private static final java.util.Map<Long,Long> TURN_SINCE=new java.util.HashMap<>(),FLY_UNTIL=new java.util.HashMap<>();
    private static final java.util.Set<Long> STALL_LOGGED=new java.util.HashSet<>();
    /**
     * Gun run on a person on foot (user 10-24: "我是明确要求武装直升机是会攻击地面玩家的"; TAOV's own AI never fired on one). Fly at them
     * nose-first RUN_ALT above, fire the guns while they sit inside FIRE_CONE of the gun line within FIRE_RANGE (DsMountedGuns slews the
     * round onto the lead point), break past them at RUN_BREAK and come round again once RUN_RESET out.
     */
    static void strafe(ServerLevel l,Object ship,CampaignUnit u,Vec3 foe,Vec3 foeVel){
        long sid=VS2ReflectionHelper.getShipId(ship);
        double hd=Math.hypot(foe.x-u.pos.x,foe.z-u.pos.z);
        boolean passing=PASSING.contains(sid);
        if(!passing&&hd<RUN_BREAK){PASSING.add(sid);passing=true;}else if(passing&&hd>RUN_RESET){PASSING.remove(sid);passing=false;}
        Vec3 goal=passing?u.pos.add(nose(l,ship,sid).scale(300)):new Vec3(foe.x,foe.y+RUN_ALT,foe.z);
        fly(l,ship,u,goal,false);
        if(passing||hd>FIRE_RANGE){why(l,ship,u,sid,passing?"breaking away past the target":"closing in",hd);return;}
        if(l.getGameTime()%FIRE_EVERY==0 && FrontHelicopters.visible(l,u,foe.add(0,1,0),0))
            gun(l,ship,u,foe.add(0,1,0),foeVel,true);
    }
    /** Same native gun, cone and stock check on trench and aircraft passes. Velocity is blocks/tick. */
    static void gun(ServerLevel l,Object ship,CampaignUnit u,Vec3 foe,Vec3 foeVel,boolean diagnostic){
        long now=l.getGameTime(),sid=u.shipId;
        if(now%FIRE_EVERY!=0)return;
        // The bundled gunship blueprints carry empty gun_ammo boxes: the campaign keeps its gunships' guns fed (user 10-24, no gun run ever fired).
        if(now>=STOCKED.getOrDefault(sid,0L)){if(STOCKED.size()>256)STOCKED.clear();STOCKED.put(sid,now+STOCK_EVERY);
            int put=com.yourname.radaraddon.deadlystrike.DsMountedGuns.stock(l,ship,STOCK_MIN);
            if(put>0&&STOCK_LOGGED.add(sid))com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign gunship {} ship {}: gun magazines stocked (+{} rounds)",u.blueprint,sid,put);}
        double d=foe.distanceTo(u.pos);Vec3 aim=foe.add(foeVel.scale(d/ROUND_SPEED));
        if(!diagnostic&&CampaignGepardGun.friendlyInLine(l,u.pos,aim,0))return;
        int fired=com.yourname.radaraddon.deadlystrike.DsMountedGuns.fire(l,ship,sid,aim,FIRE_CONE);
        if(diagnostic)why(l,ship,u,sid,fired>0?"firing":"in range, guns not firing: "+com.yourname.radaraddon.deadlystrike.DsMountedGuns.lastMiss.replaceAll("[0-9.]+","#"),d); // one state per kind of miss
    }
    static final int STOCK_MIN=16;static final long STOCK_EVERY=100;
    private static final java.util.Map<Long,Long> STOCKED=new java.util.HashMap<>();
    private static final java.util.Set<Long> STOCK_LOGGED=new java.util.HashSet<>();
    /**
     * Gun-run diagnostics (10-24: "这个直升机还是不会打我人", nothing in the log said why): one line when a gunship's state changes, repeated
     * at most every WHY_REPEAT ticks. "guns not firing" lists the guns and rounds aboard (out of the gun cone otherwise).
     */
    static void why(ServerLevel l,Object ship,CampaignUnit u,long sid,String state,double dist){
        long now=l.getGameTime();String key=state.replaceAll("[0-9]+","#"),was=WHY.get(sid);Long at=WHY_AT.get(sid); // a reason carrying a count is one state (10-25 log: one line a tick)
        if(key.equals(was)&&at!=null&&now-at<WHY_REPEAT)return;
        if(WHY.size()>256){WHY.clear();WHY_AT.clear();}
        WHY.put(sid,key);WHY_AT.put(sid,now);
        String detail=ship!=null&&state.startsWith("in range")?" ("+com.yourname.radaraddon.deadlystrike.DsMountedGuns.guns(l,ship)+" guns, "
                +com.yourname.radaraddon.deadlystrike.DsMountedGuns.ammunition(l,ship)+" rounds; last gun: "+com.yourname.radaraddon.deadlystrike.DsMountedGuns.lastMiss+")":"";
        com.yourname.radaraddon.RadarAddonMod.LOGGER.info("Campaign gunship {} ship {}: {}{}, target {} blocks",u.blueprint,sid,state,detail,dist<0?"?":String.valueOf((int)dist));
    }
    static final long WHY_REPEAT=600;
    private static final java.util.Map<Long,String> WHY=new java.util.HashMap<>();
    private static final java.util.Map<Long,Long> WHY_AT=new java.util.HashMap<>();
    static final double RUN_ALT=35,RUN_BREAK=120,RUN_RESET=450,FIRE_RANGE=500,FIRE_CONE=.87,ROUND_SPEED=6;static final long FIRE_EVERY=2;
    private static final java.util.Set<Long> PASSING=new java.util.HashSet<>();
    /** Last tick each hull was flown here: a hull id is reused by later spawns, so an old turn timer must not carry over. */
    private static final java.util.Map<Long,Long> LAST_FLOWN=new java.util.HashMap<>();
    static void fly(ServerLevel l,Object ship,CampaignUnit u,Vec3 goal,boolean station){
        long sid=VS2ReflectionHelper.getShipId(ship);HeliAirHover.pulse(sid);
        Long last=LAST_FLOWN.put(sid,l.getGameTime());if(last==null||l.getGameTime()-last>40){TURN_SINCE.remove(sid);FLY_UNTIL.remove(sid);PASSING.remove(sid);}
        if(LAST_FLOWN.size()>256)LAST_FLOWN.clear();
        com.yourname.radaraddon.ai.AiHeliRotor.keep(l,ship,sid); // FighterAirPilot spins the rotor only when it flies the hull itself
        Vec3 nose=nose(l,ship,sid);
        if(!station && (u.regionGoal!=null || u.task.equals("SUPPLY") || u.task.equals("RETURN")) && CampaignFront.flat(u.pos,goal)>140){
            if(u.airRoute==null)u.airRoute=new com.yourname.radaraddon.ai.tac.HeliRoute();
            if(l.getGameTime()>=u.airRefresh){
                u.airLeg=com.yourname.radaraddon.ai.tac.HeliDriver.waypoint(l,u.airRoute,u.pos,goal);
                u.airRefresh=l.getGameTime()+(u.airLeg==null?1:10);
            }
            if(u.airLeg!=null && CampaignFront.flat(u.pos,u.airLeg)>35)goal=u.airLeg;
        }else u.airLeg=null;
        double gy=goal.y;
        if(!station){BlockPos col=BlockPos.containing(u.pos.x,0,u.pos.z);if(CampaignChunks.loaded(l,col))gy=Math.max(gy,l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col.getX(),col.getZ())+CRUISE_AGL);
            gy=Math.max(gy,com.yourname.radaraddon.ai.AiAltitude.floorAhead(l,u.pos.x,u.pos.z,nose.x,nose.z,nose.x,nose.z)+CRUISE_AGL);} // en route: over the ground here and ahead (heliOrbit's floorAhead), not into a ridge
        double dy=Math.max(-.4,Math.min(.5,(gy-u.pos.y)*.04));
        double fx=goal.x-u.pos.x,fz=goal.z-u.pos.z,hd=Math.hypot(fx,fz);
        if(hd<(station?STATION_R:30)){TaovAirFlightBridge.tickTakeover(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN,nose.x,dy,nose.z,0);return;} // over the spot: hold, settle to the height (and no spinning on a point)
        fx/=Math.max(1e-6,hd);fz/=Math.max(1e-6,hd);
        double dot=nose.x*fx+nose.z*fz;
        long now=l.getGameTime();
        if(dot<ALIGN&&now>=FLY_UNTIL.getOrDefault(sid,0L)){ // turn on the spot first
            Long started=TURN_SINCE.get(sid);if(started==null){if(TURN_SINCE.size()>256){TURN_SINCE.clear();FLY_UNTIL.clear();}TURN_SINCE.put(sid,now);started=now;}long since=started;
            if(now-since<TURN_LIMIT){
                double diff=Math.toDegrees(Math.atan2(fx,fz))-Math.toDegrees(Math.atan2(nose.x,nose.z));diff=((diff%360)+540)%360-180; // same sign convention as heliOrbit
                TaovAirFlightBridge.tickHoverYaw(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN,Math.copySign(Math.min(1,Math.abs(diff)/18),diff));return;}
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
        TaovAirFlightBridge.tickTakeover(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN,fx,dy,fz,speed);
    }
}
