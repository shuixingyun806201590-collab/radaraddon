package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** Only the current, verified campaign order can supply an inland objective and a city radius. */
public record CampaignBeach(UUID sponsor, int x, int z, int radius, int shoreX, int shoreZ) {
    public static CampaignBeach current(ServerLevel level) {
        OperationBoard board=OperationBoard.get(level);
        int slot=board.active();
        if(slot<0)return null;
        var cities=CampaignCityData.get(level);
        var shore=board.shore(cities,slot);
        if(shore==null || !CampaignCityBuild.operational(cities,slot) ||
                CampaignSiegeData.get(level).taken.contains(slot))return null;
        var d=CampaignSavedData.get(level);
        if(!d.enabled || !d.initialized || d.paused || !CampaignCitySiege.enabled(d))return null;
        return new CampaignBeach(board.sponsor(),cities.x[slot],cities.z[slot],cities.radius[slot],
                shore.getInt("shoreX"),shore.getInt("shoreZ"));
    }

    public boolean contains(int tx,int tz) {
        return Math.hypot((double)tx-x,(double)tz-z)<=radius
                || Math.hypot((double)tx-shoreX,(double)tz-shoreZ)<=24;
    }
}
