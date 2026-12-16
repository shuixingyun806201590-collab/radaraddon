package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** One bounded cursor per road builder. Never requests a chunk. The sole durable state is a village journal. */
final class RoadsideSettlements {
    static final int NODE=-54;
    private static final int SPACING=272, MAX_PENDING=16;
    private int edge,sample=112,round;
    private RoadsideSurvey survey;
    private RoadGraph graph;
    private final java.util.LinkedHashMap<Long,Long> deferred = new java.util.LinkedHashMap<>();
    private int railIndex, railNode;

    private void defer(long key,long clock) {
        if(deferred.size()>=1024)deferred.remove(deferred.keySet().iterator().next());
        deferred.put(key,clock+1200);
    }

    boolean tick(ServerLevel l,CampaignSavedData campaign,CampaignVillageData data) {
        if(campaign.paused || campaign.regions.size()!=1 || campaign.clock%4==3)return false;
        CampaignRoadData rd=CampaignRoadData.get(l);
        if(!rd.build[0] || rd.graphs[0]==null)return false;
        if(graph!=rd.graphs[0]){
            graph=rd.graphs[0];survey=null;edge=round=0;sample=112;deferred.clear();
        }
        if(!graph.warmBlockMask(CampaignRoads.PARAMS,CampaignRoads.builder(0)::cachedLine,256)
                || !CampaignRoadQuery.planningReady(l))return false;
        int pending=0;
        for(var s:data.sites.values()) {
            if(s.node!=NODE || s.compacted)continue;
            pending++;
            if(s.cursor>=s.writes.size()){
                CampaignVillages.compact(s);data.setDirty();continue;
            }
            if(CampaignVillages.state(l,s.writes.get(s.cursor).pos())==null)continue;
            if(!CampaignBudget.take())return false;
            // maintain() already checked remote leases. Do not tear them down for this short turn.
            VillageContinuation.place(l,campaign,null,data,s,700_000L);
            if(s.cursor>=s.writes.size()){CampaignVillages.compact(s);data.setDirty();}
            return true;
        }
        if(pending>=MAX_PENDING || graph.edges.isEmpty())return false;
        long until=System.nanoTime()+750_000L;
        if(survey==null) {
            for(int i=0;i<12 && System.nanoTime()<until && survey==null;i++)next(l,campaign,data);
            if(survey==null)return false;
        }
        // Scan the frozen routes in slices. No global rail walk on each sample.
        if(!railClear(l,campaign.clock,until))return false;
        survey.step(l,campaign,until);
        if(survey.done()){
            var s=survey.finish();
            if(s!=null && available(l,campaign,data,survey.x,survey.z) &&
                    CampaignRoadQuery.builtClass(l,survey.x,survey.z)==CampaignRoadQuery.ROAD) {
                data.sites.put("roadside:"+s.anchor,s);
                data.setDirty();
            } else defer(survey.anchor,campaign.clock);
            survey=null;
        }
        return false;
    }

    private void next(ServerLevel l,CampaignSavedData campaign,CampaignVillageData data) {
        if(edge>=graph.edges.size()){edge=0;round=(round+1)%8;}
        RoadEdge e=graph.edges.get(edge);
        RoadLine line=CampaignRoads.builder(0).cachedLine(e);
        if(!e.usable() || line==null || sample+100>=line.n || !CampaignRoads.retained(0,e.id)) {
            edge++;sample=112;return;
        }
        int i=sample + (round/2)*20-30;
        sample+=SPACING;
        if(!CampaignRoadBuilder.isDone(e,i/RoadSection.SECTION) || line.kind[i]!=RoadKind.GROUND)return;
        int x=line.x[i],z=line.z[i];
        if(CampaignVillages.chunk(l,x,z)==null || CampaignRoadQuery.builtClass(l,x,z)!=CampaignRoadQuery.ROAD)return;
        long key=BlockPos.asLong(x,line.y[i]-1,z);
        if (deferred.getOrDefault(key,0L)>campaign.clock)return;
        long seed=CampaignVillageLayout.seed(l.getSeed(),e.id,x,z);
        int sign=((seed^round)&1)==0 ? 1:-1;
        int dx=Math.abs(line.dx[i])>=Math.abs(line.dz[i])?0:sign;
        int dz=dx==0?sign:0;
        if(CampaignVillages.chunk(l,x+dx*21,z+dz*21)==null || !available(l,campaign,data,x,z))return;
        railIndex=railNode=0;
        survey=new RoadsideSurvey(x,line.y[i]-1,z,dx,dz,seed);
    }

    private static boolean available(ServerLevel l,CampaignSavedData d,CampaignVillageData data,int x,int z) {
        if(!d.regions.get(0).contains(x,z) || CampaignTerrain.protectedArea(l,x,z))return false;
        for(var n:d.nodes.values())if(Math.hypot(n.pos.x-x,n.pos.z-z)<230)return false;
        CampaignCityData cd=CampaignCityData.get(l);
        for(int k=0;k<CampaignCityData.SLOTS;k++)
            if(cd.vertex(k) && Math.hypot(cd.x[k]-x,cd.z[k]-z)<cd.radius[k]+145)return false;
        for(var s:data.sites.values()){
            var a=BlockPos.of(s.anchor);
            if(Math.hypot(a.getX()-x,a.getZ()-z)<178)return false;
        }
        return true;
    }

    private boolean railClear(ServerLevel l,long clock,long until) {
        var lines=CampaignRailData.get(l).lines;
        int x=survey.x,z=survey.z;
        while(railIndex<lines.size()){
            var rail=lines.get(railIndex);
            if(rail.state==CampaignRailData.BUILDING || rail.state==CampaignRailData.BUILT){
                while(railNode+4<rail.nodes.length){
                    if(System.nanoTime()>=until)return false;
                    int j=railNode;
                    railNode+=5;
                    int a=rail.nodes[j], b=rail.nodes[j+1];
                    int prev=Math.max(0,j-5);
                    double vx=rail.nodes[prev]-a, vz=rail.nodes[prev+1]-b;
                    double k=Math.max(0,Math.min(1,((x-a)*vx+(z-b)*vz)/Math.max(1,vx*vx+vz*vz)));
                    double dx=x-a-k*vx,dz=z-b-k*vz;
                    if(dx*dx+dz*dz<110*110){
                        defer(survey.anchor,clock);
                        survey=null;
                        return false;
                    }
                }
            }
            railIndex++;
            railNode=0;
        }
        return true;
    }
}
