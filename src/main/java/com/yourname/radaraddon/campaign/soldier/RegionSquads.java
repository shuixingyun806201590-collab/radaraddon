package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.RegionOrders;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Consumer;

/** Reads the existing rosters. Only changes the shared movement objective; manual orders always win. */
public final class RegionSquads {
    private RegionSquads() {}
    public static void collect(ServerLevel l, Consumer<Participant> sink) {
        Map<String,List<SoldierMob>> groups=new HashMap<>();
        for(FriendlySoldier s:FriendGroup.all(l)) {
            if(s.postGroup!=null || s.owner==null || s.idle || !s.isAlive() || s.isPassenger() || s.squadData==null)continue;
            groups.computeIfAbsent("F"+s.squad,k->new ArrayList<>()).add(s);
        }
        for(SiegeSoldier s:SiegeInfantry.everyone()) {
            if(s.level()!=l || !s.isAlive() || s.isPassenger())continue;
            groups.computeIfAbsent("S"+s.squad,k->new ArrayList<>()).add(s);
        }
        groups.forEach((key,group)->{
            UUID owner=null;
            int town=-1;
            boolean ok=true;
            double x=0,z=0;
            for(SoldierMob m:group) {
                if(m instanceof FriendlySoldier s) {
                    owner=s.owner;
                    ok &= s.autonomous() && !s.squadData.skipPick(l.getGameTime());
                } else if(m instanceof SiegeSoldier s) {
                    town=s.town;
                    SoldierSquad q=SiegeInfantry.squad(s);
                    ok &= q!=null && !q.skipPick(l.getGameTime());
                }
                x+=m.getX();z+=m.getZ();
            }
            sink.accept(new Participant(key,owner,town,Participant.FOOT,x/group.size(),z/group.size(),group.size(),ok,true));
        });
    }

    static Vec3 goal(ServerLevel l,String key,double y) {
        return RegionOrders.location(l,key,y);
    }
}
