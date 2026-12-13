package com.yourname.radaraddon.campaign.city;

public class CityScaleCheck {
 public static void main(String[] args) {
  for(String arg:args) check(Integer.parseInt(arg));
 }
 static void check(int r) {
  CityTerrain t=new CityTerrain(){
   public int ground(int x,int z){return 70;}
   public int water(int x,int z){return Integer.MIN_VALUE;}
   public int seaLevel(){return 63;}
  };
  CityParams p=new CityParams();p.radius=r;p.capital=CityParams.capitalRadius(r);
  var plan=CityPlanner.plan(t,p,0,0,r+(p.capital?6:12),0,70,1234L);
  System.out.println("radius="+r+" blocks="+plan.size()+" houses="+plan.houses.size()+" streets="+plan.streets.size()+" station="+(plan.station!=null)+" airport="+(plan.airport!=null));
  if(plan.size()==0)System.out.println(plan.log); if(plan.station==null||plan.streets.isEmpty()||p.capital&&plan.airport==null)throw new AssertionError();
 }
}
