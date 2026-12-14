package com.yourname.radaraddon.campaign.city;
import java.util.Arrays;
public class CityRoadCheck {
    public static void main(String[] args) {
        int r=380, n=CityHeights.span(r);
        CityHeights h=new CityHeights(-n/2,-n/2,n,63);
        Arrays.fill(h.ground,70);
        Arrays.fill(h.water,Integer.MIN_VALUE);
        for(int z=-250;z<=250;z++)h.reserveRoad(355+z/12,z,7,392,0);
        CityParams p=new CityParams();
        p.radius=r;
        if (args.length>0) CityPlanner.forVersion(p,Integer.parseInt(args[0]));
        var plan=CityPlanner.plan(h,p,0,0,-392,0,70,1234L);
        var kinds=new java.util.TreeMap<String,Integer>();
        for (var house:plan.houses) {
            String k=house.type.startsWith("rt:") ? CityHouses.kindOf(house.type) : "turned";
            kinds.merge(k,1,Integer::sum);
            if (house.type.endsWith(":kiefhoek")) kinds.merge("low",1,Integer::sum);
        }
        System.out.println("v"+p.version+" "+kinds);
        if (p.version == 53 && (kinds.getOrDefault("low",0)<50 || kinds.getOrDefault("park",0)<5))
            throw new AssertionError("insufficient low-rise housing or parks");
        if (p.version == 52 && plan.houses.size()!=2235) throw new AssertionError("v52 changed");
        int overlap=0;
        for(long c:plan.farm) if(h.blocked.contains(c))overlap++;
        for(var house:plan.houses)
            for(int x=house.rect[0];x<=house.rect[2];x++)
                for(int z=house.rect[1];z<=house.rect[3];z++)if(h.blocked(x,z))overlap++;
        System.out.println("houses="+plan.houses.size()+" farm="+plan.farm.size()+" overlap="+overlap);
        if(plan.houses.isEmpty()||plan.farm.isEmpty()||overlap!=0)throw new AssertionError(plan.log);
    }
}
