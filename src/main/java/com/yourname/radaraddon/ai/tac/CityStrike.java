package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.campaign.*;
import com.yourname.radaraddon.radionet.AirSupportOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

final class CityStrike {
    AirStrikeRequestBoard board;
    Vec3 entry;
    private long next;
    private Vec3 assigned;
    private boolean retain;
    private long hull;
    private java.util.UUID person;
    boolean orbit;
    void update(ServerLevel l,long id,boolean friendly){
        board=null;
        if(friendly){
            for(var s:AirSupportOps.all())if(s.cityMission>=0 && s.shipId==id){
                board=SquadThreatMemory.of(l,true).strikes;
                return;
            }
        }else if(CampaignAiPilots.cityAttack(id))board=SquadThreatMemory.of(l,false).strikes;
    }
    GaTarget choose(ServerLevel l,long id,Vec3 own,boolean heli,GaTarget direct){
        if(board==null)return direct;
        long now=l.getGameTime();
        long ship=direct==null?0:direct.shipId;
        var player=direct==null?null:direct.player;
        if(now>=next || ship!=hull || !java.util.Objects.equals(person,player)){
            next=now+10;person=player;hull=ship;
            boolean priority=player!=null && l.getPlayerByUUID(player)!=null ||
                ship>0 && l.players().stream().anyMatch(p->CampaignIntel.playerShip(p)==ship);
            if(priority){
                String key=ship>0?"ship:"+ship:player.toString();
                board.post(new SquadThreatMemory.Contact(key,-1,null,0,net.minecraft.core.BlockPos.containing(direct.pos),
                    SquadThreatMemory.Threat.PLAYER_HOSTILE,now,own,direct.pos,false));
            }
            assigned=board.claim(now,id,own,heli,direct==null?null:direct.pos,priority);
            retain=direct!=null && assigned==direct.pos;
        }
        if(retain)return direct;
        return assigned==null?null:GaTarget.point(assigned,own.distanceTo(assigned));
    }
}
