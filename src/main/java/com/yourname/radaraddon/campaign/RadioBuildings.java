package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.coordination.HouseLot;
import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.city.CityPlan.House;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Server-owned, bounded plan cache. No live world access from a city planner thread. */
final class RadioBuildings {
    final Map<UUID,Long> queries=new HashMap<>();
    private final Map<String,CompletableFuture<SiegeHouses>> cache=new LinkedHashMap<>(8,.75f,true);
    private final Map<House,int[]> shapes=new WeakHashMap<>();
    private long retry;
    private List<House> nearby(ServerLevel level,int x,int z,int range,CompoundTag response){
        CampaignCityData cd=CampaignCityData.get(level);
        List<House> hits=new ArrayList<>();
        for(int i=0;i<CampaignCityData.SLOTS;i++){
            if(cd.state[i]!=CampaignCityData.BUILT || CampaignCityBuild.undoing(i) ||
                Math.max(Math.abs(cd.x[i]-x),Math.abs(cd.z[i]-z))>cd.radius[i]+range+32)continue;
            String id=i+"/"+cd.x[i]+"/"+cd.z[i]+"/"+cd.seed[i]+"/"+cd.planner[i];
            var task=cache.get(id);
            if(task==null){
                var active=CampaignCitySiege.buildingIndex(i);
                CityPlan live=CampaignCityBuild.planOf(i);
                if(active!=null)task=active;
                else if(live!=null)task=CompletableFuture.supplyAsync(()->new SiegeHouses(live),CampaignCityBuild.pool());
                else if(level.getGameTime()>=retry && cache.values().stream().allMatch(CompletableFuture::isDone)){
                    var plan=CampaignCityBuild.replan(cd,i);
                    retry=level.getGameTime()+40;
                    task=plan==null?null:plan.thenApplyAsync(SiegeHouses::new,CampaignCityBuild.pool());
                }
                if(task!=null){
                    cache.put(id,task.exceptionally(e->{
                        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[Radio] Building index unavailable for {}",id,e);
                        return null;
                    }));
                    if(cache.size()>6)cache.remove(cache.keySet().iterator().next());
                    task=cache.get(id);
                }
            }
            if(task==null || !task.isDone()){
                if(response!=null)response.putBoolean("pending",true);
                continue;
            }
            var index=task.getNow(null);
            if(index==null){cache.remove(id);continue;}
            for(House h:index.buildings){
                int[] b=h.rect;
                if(x+range<b[0] || x-range>b[2] || z+range<b[1] || z-range>b[3])continue;
                if(range!=0 || contains(h,x,z))hits.add(h);
            }
        }
        return hits;
    }
    SiegeHouses index(House house){
        for(var task:cache.values()){
            var index=task.getNow(null);
            if(index!=null && index.buildings.contains(house))return index;
        }
        return null;
    }
    static boolean contains(House h,int x,int z){
        int[] b=h.rect;
        return x>=b[0] && x<=b[2] && z>=b[1] && z<=b[3] && (h.cells==null || h.cells.contains(CityPlan.cell(x,z)));
    }
    House at(ServerLevel level,int x,int z){
        var list=nearby(level,x,z,0,null);
        return list.isEmpty()?null:list.get(0);
    }
    CompoundTag describe(ServerLevel level,int x,int z){
        CompoundTag tag=new CompoundTag();
        tag.putInt("x",x);tag.putInt("z",z);
        ListTag lots=new ListTag();
        for(House h:nearby(level,x,z,40,tag)){
            int[] shape=shapes.computeIfAbsent(h,k->HouseLot.encode(k.doorX,k.doorZ,k.rect,
                k.cells==null?null:(a,b)->contains(k,a,b)));
            CompoundTag lot=new CompoundTag();
            lot.putIntArray("shape",shape);lots.add(lot);
        }
        tag.put("lots",lots);
        return tag;
    }
}
