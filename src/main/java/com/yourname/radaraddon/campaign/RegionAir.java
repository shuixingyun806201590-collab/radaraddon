package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.Participant;
import com.yourname.radaraddon.ai.tac.GaSupport;
import com.yourname.radaraddon.ai.tac.SupportDrivers;
import com.yourname.radaraddon.ai.tac.TacV;
import com.yourname.radaraddon.campaign.contest.ContestGroundPlan;
import com.yourname.radaraddon.radionet.AirSupportOps;
import com.yourname.radaraddon.radionet.AirSupportSortie;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Borrow only the navigation centre of an existing idle flight. No ownership or lifecycle changes. */
final class RegionAir {
    private final Map<String,CampaignUnit> nativeFlights=new HashMap<>();
    private final Map<String,GaSupport> borrowed=new HashMap<>();
    private final Map<String,AirSupportSortie> flights=new HashMap<>();

    static boolean available(CampaignUnit u) {
        return u.alive() && u.fuel>60 && u.hostile==null &&
            (u.task.equals("PATROL") || u.task.equals("ENGAGE") || u.task.equals("INVESTIGATE"));
    }

    void clear() {
        nativeFlights.values().forEach(u -> u.regionGoal=null);
        borrowed.values().forEach(g -> g.regionAnchor=null);
        nativeFlights.clear(); borrowed.clear(); flights.clear();
    }

    void collect(ServerLevel l,CampaignSavedData data,boolean city,Consumer<Participant> sink) {
        clear();
        if(city) {
            Map<UUID,Integer> sites=new HashMap<>();
            for(CampaignSite site:data.sites) if(CampaignContestGround.fighting(site))
                for(SiegeSlot slot:site.slots) if(slot.unit!=null)sites.put(slot.unit,ContestGroundPlan.soldierKey(site.id));
            for(CampaignUnit u:data.units.values()) {
                int kind=switch(u.kind) {
                    case HELI -> Participant.HELI;
                    case FIGHTER -> Participant.FIGHTER;
                    case BOMBER -> Participant.BOMBER;
                    default -> 0;
                };
                if(kind==0 || !u.alive() || !CampaignIntel.inWorld(u.pos))continue;
                int town=sites.getOrDefault(u.id,CampaignCitySiege.siegeSlot(u));
                if(town<0)continue;
                String key="A"+u.id;
                nativeFlights.put(key,u);
                sink.accept(new Participant(key,null,town,kind,u.pos.x,u.pos.z,1,available(u),u.live()));
            }
        }
        for(AirSupportSortie s:AirSupportOps.all()) {
            if(s.cityMission>=0 || s.selftest || s.owner==null || s.state!=AirSupportSortie.LOITER || !l.dimension().equals(s.dim))continue;
            GaSupport g=SupportDrivers.supportOf(s.driver,s.shipId);
            if(g==null)continue;
            var pilot=com.yourname.radaraddon.ai.tac.HeliDriver.pilot(s.shipId);

            Vec3 at=VsPhysics.worldPos(VsPhysics.loadedShipById(l,s.shipId));
            if(!CampaignIntel.inWorld(at))continue;
            int kind=s.driver==2?Participant.HELI:s.driver==1?Participant.FIGHTER:Participant.BOMBER;
            String key="R"+s.id;
            borrowed.put(key,g); flights.put(key,s);
            sink.accept(new Participant(key,s.owner,-1,kind,at.x,at.z,1,g.canStrike() && (s.gunship() || l.getGameTime()<s.untilTick || pilot!=null && pilot.taxi!=null),true));
        }
    }

    AirSupportSortie transport(String key){
        AirSupportSortie s=flights.get(key);
        return s!=null && "ch53-lift".equals(s.blueprint)?s:null;
    }
    TacV heading(String key){
        var flight=flights.get(key);
        return flight==null?null:SupportDrivers.heading(flight.driver,flight.shipId);
    }
    long hull(String key){
        if(flights.containsKey(key))return flights.get(key).shipId;
        CampaignUnit unit=nativeFlights.get(key);
        return unit!=null?unit.shipId:0;
    }
    boolean allowed(String key,String team,int iff) {
        AirSupportSortie s=flights.get(key);
        return s==null || iff>0 && s.iff==iff && (s.team==null || s.team.isBlank() || s.team.equals(team));
    }

    void apply(Map<String,Vec3> destinations) {
        nativeFlights.forEach((key,u)->{
            Vec3 v=destinations.get(key);
            u.regionGoal=v!=null && available(u)?new Vec3(v.x,u.pos.y,v.z):null;
        });
        borrowed.forEach((key,g)->{
            Vec3 v=destinations.get(key);
            g.regionAnchor=v!=null && g.canStrike()?new TacV(v.x,g.anchor.y,v.z):null;
        });
    }
}
