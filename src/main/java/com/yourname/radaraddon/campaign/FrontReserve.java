package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import com.yourname.radaraddon.campaign.soldier.SoldierKind;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Reuse the campaign's roster, not a second list of soldier entities. Only
 * previously occupied posts can fight. No terrain queries and no chunk leases. */
public final class FrontReserve {
    private final Map<FrontSector, FrontRoster[]> dormant=new LinkedHashMap<>();
    private final List<FrontRoster> sources=new ArrayList<>();
    private final List<Integer> groups=new ArrayList<>();
    private static final int[] UNKITTED=new int[5];
    private long time;
    private Map<Long,FrontTanks> armor=Map.of();
    private final List<Seat> vehicles=new ArrayList<>();
    private record Seat(FrontTanks line,int slot){}
    void armor(Map<Long,FrontTanks> lines){armor=lines;}

    public static FrontReserve of(ServerLevel l){
        return CampaignSiegeData.get(l).fronts.battle.standby;
    }
    void forget(int town){
        dormant.keySet().removeIf(s->{
            if(s.edge().held()!=town && s.edge().other()!=town)return false;
            var line=armor.get(s.key());
            if(line!=null)line.retire();
            return true;
        });
    }
    void clear(){dormant.clear();sources.clear();groups.clear();vehicles.clear();armor=Map.of();}

    // Rebuild in the same pass that transfers ownership to/from FrontPlatoon.
    void advance(CampaignFronts fronts,List<FrontEdge> edges,Set<FrontSector> ground,
                 Map<Long,FrontRoster> rosters,Map<Long,FrontPressure> pressure,long now){
        clear();
        time=now;
        if(rosters.isEmpty())return;
        for(var edge:edges){
            if(edge.drill() || fronts.stage(edge.held())<1)continue;
            var bounds=FrontSector.window(edge);
            if(bounds==null)continue;
            for(int k=bounds.from();k<bounds.to();){
                var sector=FrontSector.at(edge,k);
                if(sector==null || sector.to()<=k)break;
                k=sector.to();
                // A CAS-only observer wakes hulls. The same infantry roster keeps simulating remotely.
                if(ground.contains(sector))continue;
                var p=pressure.get(edge.seed());
                section(sector,rosters,p==null?0:p.morale());
            }
        }
    }
    void section(FrontSector sector,Map<Long,FrontRoster> rosters){
        section(sector,rosters,0);
    }
    private void section(FrontSector sector,Map<Long,FrontRoster> rosters,int morale){
        var edge=sector.edge();
        int strip=Math.floorDiv(sector.from(),32);
        var home=rosters.get(edge.key(strip,edge.home(),71));
        var away=rosters.get(edge.key(strip,-edge.home(),71));
        if(home==null || away==null || !home.watch.changed() && !away.watch.changed())return;
        home.morale(morale);
        replenish(home,sector,edge.home());replenish(away,sector,-edge.home());
        dormant.put(sector,new FrontRoster[]{home,away});
    }
    // The reversible drill owns its own ledgers. Never report a test kill to
    // the campaign, and never run this pass while either platoon is physical.
    void exercise(FrontSector sector, FrontRoster[] sides, long now,FrontTanks tanks){
        clear();
        time=now;
        replenish(sides[0],sector,sector.edge().home());
        replenish(sides[1],sector,-sector.edge().home());
        dormant.put(sector,sides);
        armor=Map.of(sector.key(),tanks);
        var frames=new ArrayList<RemoteBattle>();
        sample(frames);
        RemoteBattle.resolve(frames);
        apply(frames,0);
    }

    java.util.Set<FrontSector> remoteSectors(){ return dormant.keySet(); }
    void reinforce(ServerLevel l,long now,java.util.function.ToIntFunction<FrontSector> heat){
        for(var entry:dormant.entrySet()){
            int[] count=new int[2];int height=0;
            for(int j=0;j<2;j++){
                var roster=entry.getValue()[j];
                for(int k=0;k<FrontSector.SLOTS;k++)if(roster.watch.known(k)&& !roster.replacement(k)){
                    height=roster.watch.elevation(k);count[j]++;
                }
            }
            var area=entry.getKey();
            if(FrontBattle.siege(l,area))continue;
            if(count[0]+count[1]<8 && !armor.containsKey(area.key()))continue;
            var row=armor.computeIfAbsent(area.key(),key->new FrontTanks());
            if(row.allocated())continue;
            row.quota(heat.applyAsInt(area));
            row.distant(l,area,count[0],count[1],height,now);
        }
    }

    private void replenish(FrontRoster r,FrontSector sector,int side){
        if(!r.depleted())return;
        int limit=0;
        for(int i=0;i<FrontSector.SLOTS;i++)if(r.watch.known(i))limit++;
        if(!r.ready(time,limit))return;
        for(int i=0;i<FrontSector.SLOTS;i++){
            if(!r.replacement(i) || !r.watch.known(i) || r.watch.distance(i,time)>0)continue;
            // A replacement arrives at our line, never at a fallen
            // attacker's last position on the other side of the border.
            var edge=sector.edge();
            int k=sector.clamp(edge.major(r.watch.x(i),r.watch.z(i)));
            int m=sector.line(k,side);
            r.watch.position(i,edge.x(k,m),r.watch.elevation(i),edge.z(k,m));
            r.joined(i,time);
            break;
        }
    }
    private static int role(int slot){
        return slot%5==0?SoldierKind.LMG:slot%15==4?SoldierKind.SNIPER:SoldierKind.RIFLE;
    }
    /** Add unobserved groups to the SAME simultaneous resolution as radio
     * squads and vehicles. Bind results by array position, not a display ID. */
    public void sample(List<RemoteBattle> frames){
        sources.clear();groups.clear();vehicles.clear();
        for(var entry:dormant.entrySet())for(int side=0;side<2;side++){
            var roster=entry.getValue()[side];
            var watch=roster.watch;
            for(int first=0;first<FrontSector.SLOTS;first+=5){
                int n=0;
                double x=0,y=0,z=0;
                for(int i=first;i<first+5;i++)if(watch.known(i) && !roster.replacement(i)){
                    n++;x+=watch.x(i)+.5;y+=watch.elevation(i)+1;z+=watch.z(i)+.5;
                }
                if(n==0)continue;
                int[] roles=new int[n];
                int j=0;
                for(int i=first;i<first+5;i++)if(watch.known(i) && !roster.replacement(i))roles[j++]=role(i);
                int group=first/5;
                long seed=FrontEdge.mix(entry.getKey().key()+first+side);
                // Covered posts expose themselves intermittently, unlike troops
                // in the open. Stagger one-second bursts over each 20 s period.
                boolean ready=Math.floorMod(time/20+seed,20)==0;
                // Negative contact numbers are decoded as vehicles by RadioSight.
                int marker=0x60000000 | ((int)seed&0x0fffffff);
                var frame=new RemoteBattle("P"+marker,null,RemoteBattle.FOOT,false,x/n,y/n,z/n,
                        ready,watch.pressure(group),roles,UNKITTED);
                if(side==0)frame.friendlyPost();
                frames.add(frame);sources.add(roster);groups.add(group);
            }
        }
        for(var area:dormant.keySet()){
            var line=armor.get(area.key());
            if(line==null)continue;
            for(int i=0;i<FrontArmor.CAP;i++){
                var v=line.remote(i);
                if(v==null)continue;
                frames.add(v.frame(area.key(),i,time));
                vehicles.add(new Seat(line,i));
            }
        }
    }
    public void apply(List<RemoteBattle> frames,int first){
        for(int i=0;i<sources.size();i++){
            var frame=frames.get(first+i);
            var r=sources.get(i);
            int group=groups.get(i);
            r.watch.pressure(group,RemoteBattle.stress(frame.pressure,frame.loss));
            if(frame.loss>0)r.watch.damage(r,group,frame.loss,time,frame.key.hashCode()^time);
        }
        for(int i=0;i<vehicles.size();i++){
            var seat=vehicles.get(i);
            seat.line.damage(seat.slot,frames.get(first+sources.size()+i).loss,time);
        }
        sources.clear();groups.clear();vehicles.clear();
    }
    /** Caller already deduplicated the explosion. Never debit a physical squad here. */
    public boolean near(net.minecraft.world.phys.AABB box){
        for(var s:dormant.keySet()){
            int k=(s.from()+s.to())/2;
            var e=s.edge();
            double x=e.x(k,e.at(k)),z=e.z(k,e.at(k)),pad=(s.to()-s.from())*.5+128;
            if(x+pad>=box.minX && x-pad<=box.maxX && z+pad>=box.minZ && z-pad<=box.maxZ)return true;
        }
        return false;
    }
    public boolean blast(Vec3 center,double radius){
        boolean changed=false;
        for(var pair:dormant.values())for(var r:pair){
            var watch=r.watch;
            // Only off-screen sections are in dormant. Resolve each member once
            // at their own stored position and never carry damage to a nearby slot.
            for(int i=0;i<FrontSector.SLOTS;i++){
                if(!watch.known(i) || r.replacement(i))continue;
                double d2=center.distanceToSqr(watch.x(i)+.5,watch.elevation(i)+1,watch.z(i)+.5);
                if(d2>=radius*radius)continue;
                double loss=FieldDamage.explosion(radius,Math.sqrt(d2));
                if(!(loss>0))continue;
                watch.blast(r,i,loss,time);
                changed=true;
            }
        }
        for(var area:dormant.keySet()){
            var line=armor.get(area.key());
            if(line==null)continue;
            for(int i=0;i<FrontArmor.CAP;i++){
                var v=line.remote(i);
                if(v==null)continue;
                double distance=center.distanceTo(Vec3.atCenterOf(v.pos));
                if(distance<radius){line.damage(i,(radius-distance)*4,time);changed=true;}
            }
        }
        return changed;
    }
}
