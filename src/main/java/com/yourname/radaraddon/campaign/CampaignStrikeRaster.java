package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.company.strike.StrikePhotoInput;
import com.yourname.radaraddon.company.strike.StrikePhotoRaster;

import java.util.Map;
import java.util.Set;

/** STRIKE-1：城市规划 → 侦察照片栅格（纯 Java，只依赖 campaign.city 与 strike，工作线程/离线测试用）。 */
public final class CampaignStrikeRaster {

    private CampaignStrikeRaster() {}

    public static void rasterizePlan(CityPlan plan, StrikePhotoInput in) {
        if (plan == null || in == null) return;
        int id = 1;
        for (CityPlan.House h : plan.houses) {
            StrikePhotoRaster.house(in, h.rect, h.cells, h.floor + Math.max(1, h.height), id++);
        }
        for (Map.Entry<Long, Integer> e : plan.street.entrySet()) {
            Integer k = plan.streetKind.get(e.getKey());
            byte kind = k == null || k == 0 ? StrikePhotoInput.ST_ROAD : (k == 1 ? StrikePhotoInput.ST_WALK : StrikePhotoInput.ST_PLAZA);
            StrikePhotoRaster.paved(in, e.getKey(), kind);
        }
        paveAll(in, plan.quay, StrikePhotoInput.ST_QUAY);
        paveAll(in, plan.harbour, StrikePhotoInput.ST_QUAY);
        paveAll(in, plan.bridge, StrikePhotoInput.ST_ROAD);
        paveAll(in, plan.pier, StrikePhotoInput.ST_QUAY);
        paveAll(in, plan.runway, StrikePhotoInput.ST_RUNWAY);
        paveAll(in, plan.rail, StrikePhotoInput.ST_RAIL);
    }

    private static void paveAll(StrikePhotoInput in, Set<Long> cells, byte kind) {
        if (cells == null) return;
        for (Long c : cells) if (c != null) StrikePhotoRaster.paved(in, c, kind);
    }
}
