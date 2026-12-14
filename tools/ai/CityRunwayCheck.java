package com.yourname.radaraddon.campaign.city;

import java.util.*;

public class CityRunwayCheck {
    static final CityTerrain terrain=new CityTerrain() {
        public int ground(int x,int z){return 70;}
        public int water(int x,int z){return Integer.MIN_VALUE;}
        public int seaLevel(){return 63;}
    };
    static void check(CityPlan plan,CityAirport ap,int length) {
        if(ap==null || ap.length()!=length || plan.runway.size()!=length*40)throw new AssertionError(plan.log);
        int lights=0;
        for(int a=ap.first;a<=ap.last;a++){
            for(int b=4;b<=43;b++){
                int x=ap.x(a,b),z=ap.z(a,b);
                long key=CityPlan.cell(x,z);
                String top=plan.get(x,ap.floor-1,z);
                if(!plan.runway.contains(key)||plan.street.containsKey(key)||plan.lots.contains(key)
                     || !("minecraft:white_concrete".equals(top)||"minecraft:smooth_stone".equals(top)))
                     throw new AssertionError(a+","+b+" surface "+top);
                for(int y=ap.floor;y<=ap.floor+12;y++){
                    String o=plan.get(x,y,z);
                    if(o!=null&&!o.endsWith(":air"))throw new AssertionError("obstruction "+a+","+b+" "+o);
                }
            }
            if(a>=ap.first+4 && a<=ap.last-4 && !ap.taxiway(a,51))throw new AssertionError("taxi gap");
        }
        for(int a:new int[]{ap.first-4,ap.last+4})
            if("minecraft:sea_lantern".equals(plan.get(ap.x(a,23),ap.floor-1,ap.z(a,23))))lights++;
        if(lights!=2)throw new AssertionError("thresholds "+lights);
        System.out.println("PASS "+length+"x40, 13 clear layers, taxiway, both approach lights. Blocks="+plan.size());
    }
    public static void main(String[] args) {
        CityParams p=new CityParams();p.radius=671;p.capital=true;
        if(!CityPlanner.compatible(51))throw new AssertionError("old save");
        for(int version:new int[]{51,52,53}) {
            p.version=version;
            for(double angle:new double[]{0,Math.PI/4,Math.PI/2,Math.PI*1.25}) {
                CityAirport ap=CityPlanner.airportSite(terrain,p,0,0,angle,k->false,1,true,Integer.MAX_VALUE,12,8);
                if(ap==null)throw new AssertionError("no site "+angle);
                var partial=new CityPlan(0,0,p.radius);
                partial.runway.addAll(ap.build(partial,terrain::ground,false).runway);
                check(partial,ap,version==51?300:1000);
            }
        }
        var t=CityPlanner.plan(terrain,p,0,0,683,0,70,1234L);
        check(t,t.airport,1000);
    }
}
