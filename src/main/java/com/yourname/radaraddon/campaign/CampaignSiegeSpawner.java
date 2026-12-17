package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.siege.SiegeTankPlan;
import com.yourname.radaraddon.campaign.siege.SiegeTankSpawner;
import com.yourname.radaraddon.campaign.siege.SiegeTankTown;
import net.minecraft.world.phys.Vec3;

/**
 * PL-016 S5: one town defender into the campaign — a T-72 unit (virtual until a player is near; {@link CampaignGroundTanks} builds it
 * on its spot) of the town's defenders' group, holding its sector, owned by the nearest standing node (an anchor for the save).
 * Set {@link #d} before {@link SiegeTankPlan#consume}. Top-level (project rule: types used on the tick path).
 */
final class CampaignSiegeSpawner implements SiegeTankSpawner {
	CampaignSavedData d;
    int activeTown=-1;
    CityDefense defense;
    boolean hasN90,hasIfv,ifvReady;
    int live;

	@Override
	public boolean spawn(SiegeTankTown town, int hold, int in) {
		CampaignNode owner = CampaignSiegeTanks.owner(d, town.cx, town.cz);
		if (owner == null) return false;
		Vec3 at = new Vec3(town.seedX[in], town.seedY(in), town.seedZ[in]);   // 11-12 audit: a quarter's seed has no street level (was y 1)
        String key=null;
        if(town.zone==activeTown && defense!=null){
            key=defense.nextVehicle(hasN90,hasIfv,ifvReady,live);
            if(key==null)return false;
            hasN90|="radaraddon:n90m".equals(key);
            if("radaraddon:ifv8".equals(key)){hasIfv=true;ifvReady=false;}
            live++;
        }
        CampaignUnit u = CampaignRuntime.newUnit(d, owner, CampaignKind.T72, at);
        u.group = SiegeTankPlan.group(town.zone);
        if(key!=null)u.blueprint=key;
		u.siegeSector = hold;
		// home = the sector it holds (11-12 audit: was its way in): with no goal posted (a reload) it patrols round the sector it holds
		u.home = new Vec3(town.seedX[hold], town.seedY(hold), town.seedZ[hold]);
		u.task = "PATROL";
		d.setDirty();
		return true;
	}
}
