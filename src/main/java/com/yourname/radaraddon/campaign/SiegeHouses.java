package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import java.util.HashMap;
import java.util.Map;

/** Built on the planner pool. No chunks, entities or whole city plans retained by soldiers. */
final class SiegeHouses {
    private final Map<Long,CityPlan.House> lots = new HashMap<>();
    private final Map<Long,Boolean> glass = new HashMap<>();

    final java.util.List<CityPlan.House> buildings;
    SiegeHouses(CityPlan plan) {
        buildings=java.util.List.copyOf(plan.houses);
        for (CityPlan.House h : plan.houses) {
            if (h.cells != null) {
                for (long cell : h.cells) lots.put(cell, h);
            } else {
                for (int x=h.rect[0]; x<=h.rect[2]; x++)
                    for (int z=h.rect[1]; z<=h.rect[3]; z++) lots.put(CityPlan.cell(x,z), h);
            }
        }
        plan.forEach((x,y,z,id) -> {
            boolean pane = id.equals("minecraft:glass_pane") || id.startsWith("minecraft:glass_pane[");
            if ((pane || id.equals("minecraft:glass")) && at(x,z) != null)
                glass.put(CityPlan.pack(x,y,z), pane);
        });
    }

    CityPlan.House at(int x,int z) { return lots.get(CityPlan.cell(x,z)); }

    boolean window(int x,int y,int z,boolean pane) {
        return Boolean.valueOf(pane).equals(glass.get(CityPlan.pack(x,y,z)));
    }
}
