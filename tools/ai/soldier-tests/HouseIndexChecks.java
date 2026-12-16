package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import java.util.Set;

/** Test-only access to the planner's package-private lot constructor and block writer. */
public final class HouseIndexChecks {
    public static void main(String[] args) throws Exception {
        CityPlan plan = new CityPlan(-5,8,30);
        var constructor = CityPlan.House.class.getDeclaredConstructor(String.class,int[].class,int.class,
                int.class,int.class,int.class,int.class,int.class,int.class,int.class,Set.class);
        constructor.setAccessible(true);
        var house = constructor.newInstance("angled",new int[]{-6,6,-2,10},62,0,-5,62,6,-5,5,12,
                Set.of(CityPlan.cell(-5,6),CityPlan.cell(-5,7)));
        plan.houses.add(house);
        var set = CityPlan.class.getDeclaredMethod("set",int.class,int.class,int.class,String.class);
        set.setAccessible(true);
        set.invoke(plan,-5,64,6,"minecraft:glass_pane[north=true]");
        set.invoke(plan,-5,67,6,"minecraft:glass");
        set.invoke(plan,-4,64,6,"minecraft:glass");
        set.invoke(plan,-5,68,6,"minecraft:tinted_glass");
        set.invoke(plan,-5,69,6,"minecraft:gray_stained_glass_pane[north=true]");
        var map = new SiegeHouses(plan);
        if(map.material(-5,69,6)!=SiegeHouses.GRAY_PANE || map.window(-5,69,6,true) || map.window(-5,69,6,false))
            throw new AssertionError("a gray tower pane must not match replacement glass");
        if (map.at(-5,6)!=house || map.at(-4,6)!=null || !map.window(-5,64,6,true)
                || map.window(-5,64,6,false) || !map.window(-5,67,6,false)
                || map.window(-4,64,6,false) || map.window(-5,68,6,false) || map.window(-5,65,6,true))
            throw new AssertionError("house footprint, window kind or floor mismatch");
        System.out.println("House index passed");
    }
}
