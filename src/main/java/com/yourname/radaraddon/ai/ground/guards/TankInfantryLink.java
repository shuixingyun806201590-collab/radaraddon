package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.campaign.SquadThreatMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.HashMap;

final class TankInfantryLink {
    private final HashMap<BlockPos,Long> cooldown=new HashMap<>();
    private BlockPos aperture;
    private GroundIfvTarget wall;
    private long scan,expires;
    private final HashMap<BlockPos,Long> firstShot=new HashMap<>();
    GroundIfvTarget select(GroundGuardState s,boolean friendly,long now,double reach){
        if(s.target!=null && !s.target.npc() || s.focus!=null || now<s.reserveArmorUntil){
            wall=null;return null;
        }
        if(now>=scan){
            scan=now+10;
            cooldown.values().removeIf(t->t<=now);
            var c=SquadThreatMemory.of(s.level,friendly).best(s.center,now,reach,true);
            if(c==null || cooldown.containsKey(c.aperturePos()) || !s.level.hasChunkAt(c.aperturePos())){
                wall=null;return null;
            }
            firstShot.values().removeIf(t->now-t>400);
            aperture=c.aperturePos();
            BlockPos at=aperture;
            if(s.level.getBlockState(at).isAir())at=at.below();
            Vec3 p=Vec3.atCenterOf(at);
            if(p.distanceToSqr(s.center)<18*18 || s.level.getBlockState(at).isAir())return wall=null;
            wall=new GroundIfvTarget("opening:"+at.asLong(),null,0,null,null,null,p,Vec3.ZERO,.45);
            expires=c.lastObservedTick()+300;
        }
        return now<expires?wall:null;
    }
    void fired(long now){
        if(firstShot.remove(aperture)!=null){
            cooldown.put(aperture,now+400);wall=null;
        }else firstShot.put(aperture,now);
    }
}
