package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server thread only. Neither contacts nor bids retain the world or its entities. */
public final class SquadThreatMemory {
    public enum Threat { PLAYER_HOSTILE, ARMOR, SNIPER, AT_LAUNCHER, INFANTRY_SQUAD }
    public record Contact(String key, int buildingId, CityPlan.House house, int floorIndex,
                          BlockPos aperturePos, Threat threatClass, long lastObservedTick,
                          Vec3 observer, Vec3 position, boolean urgent) {
        public double confidence(long now) { return 1-.15*((now-lastObservedTick)/100); }
        public int priority() {
            return threatClass==Threat.PLAYER_HOSTILE?0:
                threatClass==Threat.ARMOR || threatClass==Threat.AT_LAUNCHER || urgent?1:house==null?2:3;
        }
    }
    private static final Map<ServerLevel,SquadThreatMemory[]> WORLDS=new WeakHashMap<>();
    public static SquadThreatMemory of(ServerLevel l,boolean friendly){
        return WORLDS.computeIfAbsent(l,k->new SquadThreatMemory[]{new SquadThreatMemory(),new SquadThreatMemory()})[friendly?1:0];
    }
    private final Map<String,Contact> reports=new LinkedHashMap<>();
    public final AirStrikeRequestBoard strikes=new AirStrikeRequestBoard();
    private long prune;
    public Collection<Contact> contacts(long now){
        if(now>=prune){
            prune=now+20;
            reports.values().removeIf(c->c.confidence(now)<.2);
        }
        return reports.values();
    }
    public void report(ServerLevel l,String id,Threat type,Vec3 eye,Vec3 source,boolean urgent){
        long now=l.getGameTime();
        if(source==null || !Double.isFinite(source.lengthSqr()) || source.distanceToSqr(eye)>384*384)return;
        Contact old=reports.get(id);
        if(old!=null && now-old.lastObservedTick<6 && (!urgent || old.urgent))return;
        BlockPos at=BlockPos.containing(source);
        SiegeHouses map=CampaignCitySiege.houses(at.getX(),at.getZ());
        CityPlan.House house=null;
        BlockPos aperture=null;
        if(map!=null && type!=Threat.ARMOR && !id.startsWith("ship:")){
            // Backtrack towards the firing point in the immutable footprint index, even through glass.
            Vec3 ray=source.subtract(eye);
            int steps=(int)Math.ceil(ray.length());
            for(int i=0;i<=steps && steps>0;i++){
                Vec3 q=eye.lerp(source,i/(double)steps);
                CityPlan.House h=map.at((int)Math.floor(q.x),(int)Math.floor(q.z));
                if(h==null || q.y>h.floor+h.height+1 || q.y<h.floor || h==map.at((int)Math.floor(eye.x),(int)Math.floor(eye.z)))continue;
                BlockPos edge=BlockPos.containing(q);
                BlockPos door=new BlockPos(h.doorX,h.doorY,h.doorZ);
                int best=5;
                for(BlockPos p:BlockPos.betweenClosed(edge.offset(-2,-2,-2),edge.offset(2,2,2))){
                    int d=(int)edge.distSqr(p);
                    if(d>=best || map.at(p.getX(),p.getZ())!=h)continue;
                    if(p.equals(door) || p.equals(door.above()) || map.material(p.getX(),p.getY(),p.getZ())!=0
                        || d==0 && l.hasChunkAt(p) && l.getBlockState(p).isAir()){
                        aperture=p.immutable();best=d;
                    }
                }
                if(aperture!=null){house=h;break;}
                if(h==map.at(at.getX(),at.getZ())){house=h;aperture=edge;break;}
            }
        }
        if(aperture==null)aperture=at;
        int floor=house==null?0:Math.max(0,(aperture.getY()-house.doorY)/3);
        Contact c=new Contact(id,house==null?-1:map.ids.get(house),house,floor,aperture,type,now,eye,source,
            urgent || old!=null && old.urgent && now-old.lastObservedTick<40);
        reports.remove(id);
        if(reports.size()>=64)reports.remove(reports.keySet().iterator().next());
        reports.put(id,c);
        strikes.post(c);
    }
    public Contact best(Vec3 p,long now,double range,boolean buildingOnly){
        Contact pick=null;double score=-1e9;
        for(Contact c:contacts(now)){
            double dist=p.distanceTo(c.position);
            if(dist>range || c.confidence(now)<.2 || buildingOnly && (c.house==null || c.confidence(now)<.65
                || c.observer.distanceToSqr(p)>6400))continue;
            double s=-1000*c.priority()+100*c.confidence(now)-dist;
            if(s>score){score=s;pick=c;}
        }
        return pick;
    }
}
