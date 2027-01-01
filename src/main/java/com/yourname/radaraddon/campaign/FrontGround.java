package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;

/** Each opposing pair shares one compact site. Reject water and landmark ranges
 * using the campaign atlas before opening any bounded construction window. */
final class FrontGround {
    private final Map<Long,int[]> anchors=new HashMap<>();
    private final Map<Long,Double> scores=new HashMap<>();
    void save(CompoundTag tag){
        ListTag list=new ListTag();
        anchors.forEach((key,span)->{
            CompoundTag t=new CompoundTag();
            t.putLong("key",key);t.putIntArray("span",span);list.add(t);
        });
        tag.put("sites92",list);
    }
    void load(CompoundTag tag){
        for(var raw:tag.getList("sites92",Tag.TAG_COMPOUND)){
            var t=(CompoundTag)raw;
            int[] span=t.getIntArray("span");
            if(span.length==2 && span[1]>span[0] && span[1]-span[0]<=192)anchors.put(t.getLong("key"),span);
        }
    }
    void choose(ServerLevel l,CampaignFronts f,List<FrontEdge> edges,CampaignSavedData d,CampaignCityData cd){
        var terrain=l==null?null:TerrainWorldSnapshot.capture(l.getServer(),l.getSeed());
        var guide=terrain==null?null:terrain.guide();
        var choices=new ArrayList<FrontEdge>();
        scores.clear();
        for(var e:edges){
            var selected=site(e,f,guide,d,cd);
            if(selected!=null)choices.add(selected);
        }
        choices.sort(Comparator.comparingDouble(a->scores.get(a.seed())));
        int[] used=new int[cd.state.length];
        edges.clear();
        for(var e:choices){
            if(used[e.held()]>=2 || used[e.other()]>=2)continue;
            edges.add(e);used[e.held()]++;used[e.other()]++;
            anchors.put(e.seed(),new int[]{e.lo(),e.hi()});
        }
    }
    private FrontEdge site(FrontEdge e,CampaignFronts f,ContinentGuide guide,CampaignSavedData d,CampaignCityData cd){
        int start=-Math.floorDiv(-e.lo(),32),end=Math.floorDiv(e.hi(),32);
        int size=Math.min(end-start,(int)Math.floor(192.0*(e.hi()-e.lo())/Math.hypot(e.bx()-e.ax(),e.bz()-e.az())/32));
        if(size<=0)return null;
        int[] prior=anchors.get(e.seed());
        if(prior!=null && prior[0]>=e.lo() && prior[1]<=e.hi()){
            scores.put(e.seed(),-1000.0);
            return slice(e,prior[0],prior[1]);
        }
        if(prior==null && f.hasHistory()){
            for(int i=start;i<end;i++)if(f.existing(e,i)){
                // Keep the original ledger keys and coordinates of an old save's first section.
                var section=FrontSector.at(e,i*32);
                if(section!=null){
                    scores.put(e.seed(),-2000.0);
                    return slice(e,section.from(),section.to());
                }
            }
        }
        if(size<3)return null;
        double[] water=new double[6];
        double best=Double.POSITIVE_INFINITY;
        int chosen=0;
        for(int n=0;n<=Math.min(12,end-start-size);n++){
            int a=start+n*(end-start-size)/Math.max(1,Math.min(12,end-start-size));
            double score=Math.abs(2.0*a+size-end-start)/Math.max(1,end-start);
            boolean good=true;
            for(int offset:new int[]{12,16*size,32*size-12}){
                int k=a*32+offset;
                for(int side=-1;side<=1;side+=2){
                    int m=FrontPlan.center(e,k,side,0),x=e.x(k,m),z=e.z(k,m);
                    if(!FrontSurvey.inDistrict(d,cd,e,side,x,z)){good=false;break;}
                    if(guide==null)continue;
                    if(guide.trunks().reserved(x,z,25) || guide.coast(x,z)<24 || guide.slide(x,z)>4 || guide.lift(x,z)>36 ||
                            guide.water(x,z,water) && water[0]<10){good=false;break;}
                    score+=Math.abs(guide.lift(x,z))*.5-3*guide.erosion(x,z);
                }
                if(!good)break;
            }
            if(good && score<best){best=score;chosen=a;}
        }
        if(!Double.isFinite(best))return null;
        scores.put(e.seed(),best);
        return slice(e,chosen*32,(chosen+size)*32);
    }
    private static FrontEdge slice(FrontEdge e,int a,int b){
        return new FrontEdge(e.held(),e.other(),e.x(a,e.at(a)),e.z(a,e.at(a)),
                e.x(b,e.at(b)),e.z(b,e.at(b)),e.home(),e.seed(),e.close());
    }
}
