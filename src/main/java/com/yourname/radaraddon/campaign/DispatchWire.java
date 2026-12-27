package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Authoritative terminal callbacks only. No player-nearest-to-the-blast attribution. */
public final class DispatchWire {
    private DispatchWire() {}

    public static String actor(ServerLevel level,UUID id) {
        if(id==null) return "";
        var player=level.getServer().getPlayerList().getPlayer(id);
        return player==null?"":player.getGameProfile().getName();
    }

    static String unit(ServerLevel l,Map<UUID,? extends Number> presence,String fallback) {
        UUID first=null;
        long most=0;
        for(var entry:presence.entrySet()) {
            long score=entry.getValue().longValue();
            if(score>most) { first=entry.getKey(); most=score; }
        }
        String player=actor(l,first);
        return player.isBlank()?fallback:player+" 等";
    }

    static String location(CampaignCityData cities,CampaignSavedData data,int x,int z) {
        int nearest=-1;
        double distance=Double.POSITIVE_INFINITY;
        for(int i=0;i<CampaignCityData.SLOTS;i++) {
            if(!cities.vertex(i)) continue;
            double r=Math.hypot((double)x-cities.x[i],(double)z-cities.z[i]);
            if(r<distance && r<=Math.max(768,cities.radius[i]+256)) { nearest=i; distance=r; }
        }
        String xy="["+x+", "+z+"]";
        if(nearest>=0) {
            String name=CampaignCitySiege.capital(cities,nearest)?"首都":"城镇 "+(nearest/CampaignCityData.ZONES+1);
            return name+(distance>cities.radius[nearest]?"近郊":"")+xy;
        }
        for(int i=0;i<data.regions.size();i++)
            if(data.regions.get(i).contains(x,z)) return "第"+(i+1)+"战区"+xy;
        return xy;
    }

    static void town(ServerLevel l,int slot,String kind,String actor,String result) {
        var cities=CampaignCityData.get(l);
        if(!cities.vertex(slot)) return;
        report(l,kind,kind+":"+slot+":"+result+":"+l.getGameTime(),actor,
                new Vec3(cities.x[slot],0,cities.z[slot]),result);
    }

    public static boolean report(ServerLevel l,String kind,String identity,String actor,Vec3 worldPos,String result) {
        if(l==null || !VsPhysics.isLiveLevel(l) || !l.getServer().isSameThread() || l!=l.getServer().overworld()
                || !CampaignIntel.inWorld(worldPos) || identity==null || identity.isBlank()) return false;
        var data=CampaignSavedData.get(l);
        if(data.foreign!=null) return false;
        int x=(int)Math.floor(worldPos.x),z=(int)Math.floor(worldPos.z);
        var event=new DispatchEvent(l.getGameTime(),l.getDayTime(),kind,identity,actor,x,z,
                location(CampaignCityData.get(l),data,x,z),result);
        return data.dispatch.receive(l,data,event);
    }

    // At most 32 active zones. Read the loaded surface only, without tickets, while the existing heartbeat runs.
    static void rainfall(ServerLevel l,CampaignSavedData d) {
        if(d.paused || d.foreign!=null || l.getGameTime()%100!=0) return;
        Set<Long> wet=d.dispatch.raining;
        Set<Long> present=new HashSet<>();
        for(int i=0;i<d.ruins.size();i++) {
            if(d.ruinUntil.get(i)<=d.clock) continue;
            Vec3 zone=d.ruins.get(i);
            int x=(int)Math.floor(zone.x),z=(int)Math.floor(zone.z);
            long id=BlockPos.asLong(x,0,z);
            present.add(id);
            var chunk=RegionalWeatherAccess.loaded(l,x,z);
            if(chunk==null) continue;
            int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15)+1;
            BlockPos at=new BlockPos(x,y,z);
            boolean rain=RegionalWeatherAccess.enabled(l)?RegionalWeatherAccess.rainingAt(l,at):l.isRainingAt(at);
            if(!rain) wet.remove(id);
            else if(wet.add(id)) report(l,"rain","rain:"+id,"气象哨",zone,"确认辐射区出现黑雨，户外人员请掩蔽");
        }
        wet.retainAll(present);
    }
}
