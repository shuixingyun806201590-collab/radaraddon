package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import com.yourname.radaraddon.campaign.soldier.SiegeInfantry;
import com.yourname.radaraddon.campaign.soldier.SquadTemplate;
import com.yourname.radaraddon.para.ParatrooperEntity;
import com.yourname.radaraddon.radionet.AirdropOps;
import com.yourname.radaraddon.radionet.AirdropSortie;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One active operation board. Track the stick independently of the IL-76 leaving the map. */
final class CityAirlift {
    private static CityAirlift current;
    private static long lastLaunch=-1000;
    private final AirdropSortie sortie;
    private final CampaignSiegeInfantryOrder order;
    private final List<UUID> seats;
    private final Set<UUID> pending;
    private int squad=-1;

    private CityAirlift(AirdropSortie sortie,CampaignSiegeInfantryOrder order){
        this.sortie=sortie;
        this.order=order;
        seats=List.copyOf(sortie.troops);
        pending=new HashSet<>(seats);
    }

    static void request(ServerLevel l,CampaignSavedData d,int town,int sector,SiegeZone zone,int room,long interval){
        int size=SquadTemplate.INFANTRY.roster(0).length;
        if(!AirCorps.canLift(d.config.get("airdrop_enabled")>0,current!=null || SiegeInfantry.pendingGarrison(town,SquadTemplate.INFANTRY.order),
                room,size,d.clock-lastLaunch,interval))return;
        // City missions use reserved high keys, distinct from normal stronghold ids and paid sorties.
        int site=Integer.MAX_VALUE-town;
        Vec3 point=new Vec3(zone.x+.5,zone.level,zone.z+.5);
        lastLaunch=d.clock;
        String err=AirdropOps.launchCampaign(l,site,"campaign-city-"+town,point,size,l.random.nextDouble()*360);
        if(err!=null){
            RadarAddonMod.LOGGER.warn("[Siege] IL-76 town {} launch refused: {}",town,err);
            return;
        }
        for(var flight:AirdropOps.sorties()){
            if(flight.campaignSite!=site || flight.dim!=l.dimension())continue;
            current=new CityAirlift(flight,new CampaignSiegeInfantryOrder(town,SquadTemplate.INFANTRY.order,
                    size,sector,point.x,point.z,d.clock));
            if(flight.troops.size()!=size){end(l,town);return;}
            for(var t:AirdropOps.living(l,flight))t.cityDrop();
            RadarAddonMod.LOGGER.info("[Siege] IL-76 town {} sortie {} seats {}",town,flight.id,size);
            return;
        }
    }

    static void tick(ServerLevel l,boolean enabled){
        CityAirlift f=current;
        if(f==null)return;
        int town=f.order.town;
        if(!enabled || !CampaignCitySiege.airborne(l,town) || !CampaignCitySiege.besieged(town)
                || l.getGameTime()-f.sortie.startTick>7200){
            end(l,town);
            return;
        }
        for(int i=0;i<f.seats.size();i++){
            UUID id=f.seats.get(i);
            if(!f.pending.contains(id))continue;
            if(!(l.getEntity(id) instanceof ParatrooperEntity t) || !t.isAlive()){
                f.pending.remove(id);
                continue;
            }
            if(!t.cityLanded() || t.isPassenger() || !t.onGround())continue;
            if(CampaignCitySiege.room(l,town,CityCorps.AIR_ASSAULT)<=0)t.discard();
            else f.squad=SiegeInfantry.landCityMember(l,f.order,f.squad,i,t);
            if(t.isRemoved())f.pending.remove(id);
        }
        if(f.pending.isEmpty() && f.sortie.phase==AirdropSortie.DONE)current=null;
    }
    static String status(int town){
        if(current==null || current.order.town!=town)return "IL-76 待命";
        return current.pending.isEmpty()?"IL-76 返航":"IL-76 空投中 · 待落地 "+current.pending.size();
    }
    static void end(ServerLevel l,int town){
        if(current==null || current.order.town!=town)return;
        for(var t:AirdropOps.living(l,current.sortie))t.discard();
        AirdropOps.close(l.getServer(),current.sortie,"city siege ended");
        current=null;
    }
    static void reset(){current=null;lastLaunch=-1000;}
}
