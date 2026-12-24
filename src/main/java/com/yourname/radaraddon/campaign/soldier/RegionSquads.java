package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.ai.coordination.*;
import com.yourname.radaraddon.campaign.RegionOrders;
import com.yourname.radaraddon.campaign.DeckSeat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.Consumer;

/** Reads the existing rosters. Only changes the shared movement objective; manual orders always win. */
public final class RegionSquads {
    private RegionSquads() {}
    public static boolean eligibleForPickup(FriendlySoldier s,UUID owner) {
        return owner.equals(s.owner) && s.postGroup==null && !s.idle && s.isAlive() && !s.isPassenger()
            && (s.autonomous() || s.following) && s.squadData!=null && !s.squadData.skipPick(s.level().getGameTime());
    }
    public static List<FriendlySoldier> manifest(ServerLevel l,UUID owner,Set<String> selected) {
        if(selected.isEmpty())return List.of();
        return FriendGroup.of(l,owner).stream().filter(s->eligibleForPickup(s,owner)
            && selected.contains("F"+s.squad)).sorted(Comparator.comparing(FriendlySoldier::getUUID)).toList();
    }
    public static List<FriendlySoldier> passengers(ServerLevel l,UUID owner,Set<String> selected,Vec3 near) {
        return FriendGroup.of(l,owner).stream().filter(s->eligibleForPickup(s,owner) && !s.boarding()
            && (selected.isEmpty() || selected.contains("F"+s.squad)) && s.distanceToSqr(near)<=48*48)
            .sorted(Comparator.comparingDouble(s->s.distanceToSqr(near))).limit(6).toList();
    }
    /** Caller has already checked membership and radio access. No enemy or raw pressure data. */
    public static void describe(ServerLevel l,Participant p,net.minecraft.nbt.CompoundTag row){
        if(p.owner()==null || p.type()!=Participant.FOOT || !p.key().startsWith("F"))return;
        SquadMind mind=null;
        int riders=0;
        String reason="";
        int affected=0;
        for(var s:FriendGroup.of(l,p.owner())){
            if(s.postGroup!=null || !s.isAlive() || s.squadData==null || !p.key().equals("F"+s.squad))continue;
            mind=s.squadData.mind;
            if(s.getVehicle() instanceof DeckSeat)riders++;
            if(s.isPassenger())continue;
            String why=s.motion.reason(l.getGameTime());
            if(why.isBlank() || why.equals("行进") || why.equals("接令"))continue;
            if(reason.isEmpty())reason=why;
            if(why.equals(reason))affected++;
        }
        if(mind==null)return;
        if(riders>0){row.putInt("riders",riders);row.putString("state","已乘车 "+riders+"/"+p.size());}
        row.putString("profile",mind.profile.label);
        row.putString("mood",mind.stress.mood().label);
        if(affected>0)row.putString("activity",reason+" "+affected);
    }
    public static List<FriendlySoldier> members(ServerLevel l,Participant p) {
        return FriendGroup.of(l,p.owner()).stream().filter(s->!s.idle && s.isAlive() && s.postGroup==null &&
            s.squadData!=null && s.autonomous() && !s.meetingTransport() && !s.squadData.skipPick(l.getGameTime()) &&
            (!s.isPassenger() || s.getVehicle() instanceof DeckSeat) && p.key().equals("F"+s.squad)).sorted(Comparator.comparingInt(FriendlySoldier::member)).toList();
    }
    public static void collect(ServerLevel l, Consumer<Participant> sink) {
        Map<String,List<SoldierMob>> groups=new HashMap<>();
        for(FriendlySoldier s:FriendGroup.all(l)) {
            if(s.postGroup!=null || s.owner==null || s.idle || !s.isAlive() || (s.isPassenger() && !(s.getVehicle() instanceof DeckSeat)) || s.squadData==null)continue;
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
            boolean walking=group.stream().anyMatch(s->!s.isPassenger());
            int count=0;
            for(SoldierMob m:group) {
                if(m instanceof FriendlySoldier s) {
                    owner=s.owner;
                    ok &= s.autonomous() && !s.squadData.skipPick(l.getGameTime());
                } else if(m instanceof SiegeSoldier s) {
                    town=s.town;
                    SoldierSquad q=SiegeInfantry.squad(s);
                    ok &= q!=null && !q.skipPick(l.getGameTime());
                }
                if(!walking || !m.isPassenger()){x+=m.getX();z+=m.getZ();count++;}
            }
            sink.accept(new Participant(key,owner,town,Participant.FOOT,x/count,z/count,group.size(),ok,true));
        });
    }

    public static int room(ServerLevel l,UUID owner){
        return FriendRules.room(FriendGroup.countOwner(owner)+RegionOrders.remote(l,owner,-1),
                FriendGroup.countAll()+RegionOrders.remote(l,null,-1),FriendRules.PER_OWNER);
    }
    public static void ground(ServerLevel l,Consumer<Participant> sink){
        for(var s:FriendGroup.all(l)){
            if(s.owner==null||s.idle||s.isPassenger()||!s.isAlive()||!s.onGround()||s.squad<0)continue;
            sink.accept(new Participant("F"+s.squad,s.owner,s.homeTown,Participant.FOOT,s.getX(),s.getZ(),1,true,true));
        }
        for(var s:SiegeInfantry.everyone())if(s.level()==l&&s.isAlive()&&!s.isPassenger()&&s.onGround()&&s.squad>=0)
            sink.accept(new Participant("S"+s.squad,null,s.town,Participant.FOOT,s.getX(),s.getZ(),1,true,true));
    }
    public static String smoke(ServerLevel l,Participant p){
        return SquadSmoke.command(l,FriendGroup.of(l,p.owner()).stream().filter(s->s.isAlive()&&!s.idle&&s.postGroup==null
                && p.key().equals("F"+s.squad)).toList());
    }
    static Vec3 goal(ServerLevel l,String key,double y) {
        return RegionOrders.location(l,key,y);
    }
}
