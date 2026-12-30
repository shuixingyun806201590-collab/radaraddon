package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTankSpawner;
import com.yourname.radaraddon.campaign.siege.SiegeTankTown;
import net.minecraft.world.phys.Vec3;

/**
 * PL-016 S5: one town defender into the campaign — a blueprint-backed armor unit (virtual until a player is near; {@link CampaignGroundTanks} builds it
 * on its spot) of the town's defenders' group, holding its sector, owned by the nearest standing node (an anchor for the save).
 * Set {@link #d} before {@link SiegeTankPlan#consume}. Top-level (project rule: types used on the tick path).
 */
final class CampaignSiegeSpawner implements SiegeTankSpawner {
	CampaignSavedData d;
    net.minecraft.server.level.ServerLevel level;
    int activeTown=-1;
    CityDefense defense;
    boolean nReady,zReady,tankReady,ifvReady;
    int live;

	@Override
	public boolean spawn(SiegeTankTown town, int hold, int in) {
        var battle=CampaignCitySiege.battle(town.zone);
		if (d == null || hold < 0 || hold >= town.count() || in < 0 || in >= town.count() || battle==null && town.holder[in] != com.yourname.radaraddon.campaign.siege.SiegeCapture.FOE
                || town.sectors.at((int)Math.floor(town.seedX[in]), (int)Math.floor(town.seedZ[in])) != in) return false;
        CampaignNode owner = CampaignSiegeTanks.owner(d, town.cx, town.cz);
		if (owner == null) return false;
		Vec3 at = new Vec3(town.seedX[in], town.seedY(in), town.seedZ[in]);   // 11-12 audit: a quarter's seed has no street level (was y 1)
        String key;
        if(town.zone==activeTown && defense!=null){
            boolean spider=defense.has(CityCorps.BIONIC);
            boolean heavy=battle==null || battle.foe.heavy(battle);
            boolean mechanized=defense.has(CityCorps.MECHANIZED);
            if(battle!=null && mechanized && nReady && !heavy && live>=defense.vehicleCap()-1)return false;
            boolean ready=nReady && (spider ? heavy && d.heavy.free(level,d,activeTown,"s50")
                    : !mechanized || heavy && d.clock>=d.heavy.due(activeTown,"n1000"));
            key=defense.nextVehicle(ready,zReady,tankReady,ifvReady,live);
            if(battle!=null){
                if(key==null)return false;
                if(heavy && CityDefense.N90.equals(key) && d.heavy.free(level,d,activeTown,"n1000"))key=CityDefense.N1000;
                at=CampaignCitySiege.pad(level,battle,false);
                if(at==null)return false;
                battle.foe.reserve(at.x,at.z);
            }else if(CityDefense.N90.equals(key) && d.heavy.free(level,d,activeTown,"n1000")) {
                var pad=HeavySite.outskirts(level,activeTown);
                if(pad!=null){key=CityDefense.N1000;at=Vec3.atBottomCenterOf(pad.above());}
            }
            if(battle==null && CityDefense.S50.equals(key)){
                var pad=HeavySite.roof(level,activeTown);
                if(pad==null) key=defense.nextVehicle(false,zReady,tankReady,ifvReady,live);
                else at=Vec3.atBottomCenterOf(pad.above());
            }
            if(key==null)return false;
            if(CityDefense.N90.equals(key)||CityDefense.N1000.equals(key)||CityDefense.S50.equals(key))nReady=false;
            if(CityDefense.Z90.equals(key))zReady=false;
            if(CityDefense.N54.equals(key))tankReady=false;
            if(CityDefense.IFV.equals(key))ifvReady=false;
            live++;
        } else return false;
        CampaignUnit u = CampaignRuntime.newUnit(d, owner, CampaignKind.ARMOR, at);
        u.group = SiegeTankPlan.group(town.zone);
        u.blueprint=key;
        u.awaitingLift=false; // A town defender builds at its assigned ground site, never on a transport.
		u.siegeSector = hold;
		// home = the sector it holds (11-12 audit: was its way in): with no goal posted (a reload) it patrols round the sector it holds
		u.home = battle!=null?at:new Vec3(town.seedX[hold], town.seedY(hold), town.seedZ[hold]);
		u.task = "PATROL";
        if(CityHeavy.heavy(CityHeavy.name(key))){
            u.home=at;
            if(battle==null)u.task=CampaignGroundTanks.HOLD_TASK;
        }
		d.setDirty();
		return true;
	}
}
