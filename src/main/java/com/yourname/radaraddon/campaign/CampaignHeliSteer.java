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

    static void fly(ServerLevel l,Object ship,CampaignUnit u,Vec3 goal,boolean station){
        long sid=VS2ReflectionHelper.getShipId(ship);HeliAirHover.pulse(sid);
        com.yourname.radaraddon.ai.AiHeliRotor.keep(l,ship,sid); // FighterAirPilot spins the rotor only when it flies the hull itself
        Vec3 nose=VS2ReflectionHelper.getShipForward(ship);if(nose==null)nose=new Vec3(0,0,1);
        double gy=goal.y;
        if(!station){BlockPos col=BlockPos.containing(u.pos.x,0,u.pos.z);if(l.hasChunkAt(col))gy=Math.max(gy,l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,col.getX(),col.getZ())+CRUISE_AGL);
            gy=Math.max(gy,com.yourname.radaraddon.ai.AiAltitude.floorAhead(l,u.pos.x,u.pos.z,nose.x,nose.z,nose.x,nose.z)+CRUISE_AGL);} // en route: over the ground here and ahead (heliOrbit's floorAhead), not into a ridge
        double dy=Math.max(-.4,Math.min(.5,(gy-u.pos.y)*.04));
        double fx=goal.x-u.pos.x,fz=goal.z-u.pos.z,hd=Math.hypot(fx,fz);
        if(hd<(station?STATION_R:30)){TaovAirFlightBridge.tickTakeover(l,ship,nose.x,dy,nose.z,0);return;} // over the spot: hold, settle to the height (and no spinning on a point)
        fx/=Math.max(1e-6,hd);fz/=Math.max(1e-6,hd);
        double dot=nose.x*fx+nose.z*fz;
        if(dot<ALIGN){ // turn on the spot first
            double diff=Math.toDegrees(Math.atan2(fx,fz))-Math.toDegrees(Math.atan2(nose.x,nose.z));diff=((diff%360)+540)%360-180; // same sign convention as heliOrbit
            TaovAirFlightBridge.tickHoverYaw(l,ship,Math.copySign(Math.min(1,Math.abs(diff)/18),diff));return;}
        double speed=station?Math.max(1.5,Math.min(22,hd/5)):Math.max(4,Math.min(CRUISE_MAX,hd/8));
        TaovAirFlightBridge.tickTakeover(l,ship,fx,dy,fz,speed);
    }
}
