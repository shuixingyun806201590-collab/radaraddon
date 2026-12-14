package com.yourname.radaraddon.campaign.city;

import java.util.List;

public class CitySearchCheck {
    public static void main(String[] args) {
        CityParams p = new CityParams();
        p.capital = true;
        p.radius = 671;
        double[][] x = {{-16000,16000,16000,-16000}}, z = {{-16000,-16000,16000,16000}};
        for (int origin : new int[]{0,18000}) {
            var progress = new CitySiting.CapitalSearch();
            CityTerrain coast = new CityTerrain() {
                public int ground(int x,int z){return x>16000 ? 34 : 70;}
                public int water(int x,int z){return x>16000 ? 63 : Integer.MIN_VALUE;}
                public int seaLevel(){return 63;}
            };
            int[] found = CitySiting.capitalSite(coast,p,origin,0,0,x,z,
                    new boolean[]{true}, List.of(List.of()),-1,new int[0],progress);
            if (found == null || found[3]!=0 || found[6]!=(origin==0?1:0)) throw new AssertionError();
            System.out.println("origin="+origin+" selected="+found[0]+","+found[1]+" stage="+progress.stage);
        }
    }
}
