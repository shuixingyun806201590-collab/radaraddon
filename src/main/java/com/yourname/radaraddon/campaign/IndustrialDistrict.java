package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;

/** Same nearest-town partition as OperationGeometry.district. */
public final class IndustrialDistrict {
    public static int held(ServerLevel l,int x,int z) {
        var campaign=CampaignSavedData.get(l);
        if(!campaign.enabled || !campaign.initialized) return -1;
        var cities=CampaignCityData.get(l);
        for(var region:campaign.regions) if(region.contains(x,z)) {
            double nearest=Double.MAX_VALUE;
            int best=-1;
            for(int i=region.id;i<CampaignCityData.SLOTS;i+=CampaignCityData.ZONES) if(cities.vertex(i)) {
                double distance=Math.hypot(x-cities.x[i],z-cities.z[i]);
                if(distance<nearest) { nearest=distance; best=i; }
            }
            return best>=0 && cities.state[best]==CampaignCityData.BUILT && CampaignSiegeData.get(l).taken.contains(best)?best:-1;
        }
        return -1;
    }
}
