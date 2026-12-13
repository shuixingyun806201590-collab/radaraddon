package com.yourname.radaraddon.campaign.city;

import com.yourname.radaraddon.campaign.rail.*;
import java.util.*;

public final class TransportCheck {
 public static void main(String[] args) {
   var h = new CityHeights(-440,-440,881,63);
   for(int i=-430;i<430;i++) h.reserveRoad(i,i/2,7,392,196);
   for(int i=-400;i<350;i++) for(int d=-7;d<=7;d++)
     if(!h.blocked(i,i/2+d)) throw new AssertionError("shoulder");
   if(h.blocked(392,196)) throw new AssertionError("gate");
   if(CityParams.capitalRadius(174)||!CityParams.capitalRadius(230)||!CityParams.capitalRadius(300)
       ||CityParams.capitalRadius(380)||CityParams.capitalRadius(551)||!CityParams.capitalRadius(671))
     throw new AssertionError("radius");
   var m = new LinkedHashMap<Long,Integer>();
   var plan = new CityPlan(0,0,10);
   var rand = new Random(22);
   for(int i=0;i<200000;i++) {
     int x=rand.nextInt(380)-190,z=rand.nextInt(380)-190,id=i%800;
     long k=CityPlan.pack(x,-20,z);
     m.remove(k);m.put(k,id);plan.set(x,-20,z,"state"+id);
   }
   var it=m.entrySet().iterator();
   plan.forEach((x,y,z,id)->{
     var e=it.next();
     if(e.getKey()!=CityPlan.pack(x,y,z)||!id.equals("state"+e.getValue())||!id.equals(plan.get(x,y,z))) throw new AssertionError();
   });
   if(it.hasNext()||m.size()!=plan.size())throw new AssertionError();
   System.out.println("verified 200000 writes, old/new radii, curved road shoulders and gate");
   RailTerrain t=new RailTerrain(){
     public int ground(int x,int z){return 70;}
     public int water(int x,int z){return Integer.MIN_VALUE;}
   };
   for(int dz:new int[]{0,920}){
     var p=new RailParams();p.greed=1.5;p.trunkWeight=1.5;p.flatCrossings=true;p.overbridge=true;
     var why=new StringBuilder();
     var b=new RailPlanner(t,p,null).link(0,71,0,0,5200,71,dz,4,why);
     if(b==null)throw new AssertionError(why.toString());
     var r=CityRailLine.plan(b,CityStation.TRACK_BLOCK,(x,z)->false);
     if(r.get(0,71,0)==null||r.get(5200,71,dz)==null||r.railTrack.size()<5000)throw new AssertionError("disconnected");
     System.out.println("rail track="+r.railTrack.size()+" curves="+r.railCurves.size());
   }
 }
}
