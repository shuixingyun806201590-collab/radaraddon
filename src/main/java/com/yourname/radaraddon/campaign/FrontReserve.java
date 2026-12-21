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

    public static FrontReserve of(ServerLevel l){
        return CampaignSiegeData.get(l).fronts.battle.standby;
    }
    void forget(int town){
        dormant.keySet().removeIf(s->s.edge().held()==town || s.edge().other()==town);
    }
    void clear(){dormant.clear();sources.clear();groups.clear();}

    // Rebuild in the same pass that transfers ownership to/from FrontPlatoon.
    void advance(CampaignFronts fronts,List<FrontEdge> edges,Map<FrontSector,FrontParty[]> active,
                 Map<Long,FrontRoster> rosters,long now){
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
                if(active.containsKey(sector))continue;
                section(sector,rosters);
            }
        }
    }
    void section(FrontSector sector,Map<Long,FrontRoster> rosters){
        var edge=sector.edge();
        int strip=Math.floorDiv(sector.from(),32);
        var home=rosters.get(edge.key(strip,edge.home(),71));
        var away=rosters.get(edge.key(strip,-edge.home(),71));
        if(home==null || away==null || !home.watch.changed() && !away.watch.changed())return;
        replenish(home,sector,edge.home());replenish(away,sector,-edge.home());
        dormant.put(sector,new FrontRoster[]{home,away});
    }
    // The reversible drill owns its own ledgers. Never report a test kill to
    // the campaign, and never run this pass while either platoon is physical.
    void exercise(FrontSector sector, FrontRoster[] sides, long now){
        clear();
        time=now;
        replenish(sides[0],sector,sector.edge().home());
        replenish(sides[1],sector,-sector.edge().home());
        dormant.put(sector,sides);
        var frames=new ArrayList<RemoteBattle>();
        sample(frames);
        RemoteBattle.resolve(frames);
        apply(frames,0);
    }

    private void replenish(FrontRoster r,FrontSector sector,int side){
        if(r.missing==0)return;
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
        sources.clear();groups.clear();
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
    }
    public void apply(List<RemoteBattle> frames,int first){
        for(int i=0;i<sources.size();i++){
            var frame=frames.get(first+i);
            var r=sources.get(i);
            int group=groups.get(i);
            r.watch.pressure(group,RemoteBattle.stress(frame.pressure,frame.loss));
            if(frame.loss>0)r.watch.damage(r,group,frame.loss,time,frame.key.hashCode()^time);
        }
        sources.clear();groups.clear();
    }
    /** Caller already deduplicated the explosion. Never debit a physical squad here. */
    public boolean blast(Vec3 center,double radius){
        boolean changed=false;
        for(var pair:dormant.values())for(var r:pair){
            var watch=r.watch;
            for(int first=0;first<FrontSector.SLOTS;first+=5){
                double nearest=radius*radius;
                for(int i=first;i<first+5;i++)if(watch.known(i) && !r.replacement(i))
                    nearest=Math.min(nearest,center.distanceToSqr(watch.x(i)+.5,watch.elevation(i)+1,watch.z(i)+.5));
                if(nearest>=radius*radius)continue;
                double loss=(radius-Math.sqrt(nearest))*4;
                int group=first/5;
                watch.damage(r,group,loss,time,center.hashCode()^time);
                watch.pressure(group,watch.pressure(group)+loss*1.7);
                changed=true;
            }
        }
        return changed;
    }
}
