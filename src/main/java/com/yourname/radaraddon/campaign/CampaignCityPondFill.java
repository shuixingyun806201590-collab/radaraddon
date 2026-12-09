package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPond;
import com.yourname.radaraddon.campaign.city.CityPondPos;

/** A selected, fully checked pond being filled from its bottom within the ordinary city budget. */
final class CampaignCityPondFill {
    final long chunk;
    final CityPond pond;
    int next;
    com.yourname.radaraddon.campaign.city.CityPondStatus terminal;

    CampaignCityPondFill(long chunk, CityPond pond) {
        this.chunk = chunk;
        this.pond = new CityPond(pond.status(), pond.blocks().stream()
                .sorted(java.util.Comparator.comparingInt(CityPondPos::y).thenComparingInt(CityPondPos::x).thenComparingInt(CityPondPos::z)).toList());
    }
}
