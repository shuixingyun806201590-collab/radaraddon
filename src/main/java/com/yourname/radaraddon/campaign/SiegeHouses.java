package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import java.util.HashMap;
import java.util.Map;

/** Built on the planner pool. No chunks, entities or whole city plans retained by soldiers. */
final class SiegeHouses {
    final Map<CityPlan.House,Integer> ids = new java.util.IdentityHashMap<>();
    final Map<CityPlan.House,java.util.List<net.minecraft.core.BlockPos>> openings=new java.util.IdentityHashMap<>();
    private final Map<Long,CityPlan.House> lots = new HashMap<>();
    static final byte GLASS=1, PANE=2, GRAY_PANE=3;
    private final Map<Long,Byte> glass = new HashMap<>();

    private final Map<Long,Integer> streets;
    Integer street(int x,int z){return streets.get(CityPlan.cell(x,z));}

    final java.util.List<CityPlan.House> buildings;
    SiegeHouses(CityPlan plan) {
        // The planner has finished. Retain only the pavement lookup, not the full block plan.
        streets=plan.street;
        buildings=java.util.List.copyOf(plan.houses);
        for (CityPlan.House h : plan.houses) {
            ids.put(h,ids.size());
            if (h.cells != null) {
                for (long cell : h.cells) lots.put(cell, h);
            } else {
                for (int x=h.rect[0]; x<=h.rect[2]; x++)
                    for (int z=h.rect[1]; z<=h.rect[3]; z++) lots.put(CityPlan.cell(x,z), h);
            }
        }
        plan.forEach((x,y,z,id) -> {
            boolean pane = id.equals("minecraft:glass_pane") || id.startsWith("minecraft:glass_pane[");
            boolean gray=id.equals("minecraft:gray_stained_glass_pane") || id.startsWith("minecraft:gray_stained_glass_pane[");
            if ((pane || gray || id.equals("minecraft:glass")) && at(x,z) != null) {
                openings.computeIfAbsent(at(x,z),k->new java.util.ArrayList<>()).add(new net.minecraft.core.BlockPos(x,y,z));
                glass.put(CityPlan.pack(x,y,z),gray?GRAY_PANE:pane?PANE:GLASS);
            }
        });
    }

    CityPlan.House at(int x,int z) { return lots.get(CityPlan.cell(x,z)); }

    byte material(int x,int y,int z) {
        return glass.getOrDefault(CityPlan.pack(x,y,z),(byte)0);
    }

    boolean window(int x,int y,int z,boolean pane) {
        return material(x,y,z)==(pane?PANE:GLASS);
    }
}
