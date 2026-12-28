package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Uses the convoy builder's cached centerlines and real construction bits. No road planning or construction here. */
public final class LogisticRoads {
    private LogisticRoads(){}
    public static int town(ServerLevel l,double x,double z){
        return nearest(CampaignCityData.get(l),x,z);
    }
    static int nearest(CampaignCityData cd,double x,double z){
        double best=Double.MAX_VALUE;int result=-1;
        for(int s=0;s<CampaignCityData.SLOTS;s++){
            if(!cd.vertex(s))continue;
            double dx=x-cd.x[s],dz=z-cd.z[s],d=dx*dx+dz*dz;
            if(d<best){best=d;result=s;}
        }
        return result;
    }
    public static boolean friendly(ServerLevel l,double x,double z){
        return CampaignSiegeData.get(l).taken.contains(town(l,x,z));
    }
    public static int threat(ServerLevel level,Vec3 p){
        if(!CampaignProtection.active(level))return 0;
        int threat=friendly(level,p.x,p.z)?0:1;
        for(var u:CampaignSavedData.get(level).units.values()){
            if(!u.alive())continue;
            int range=switch(u.kind){case PAC2,PAC3->1800;case TOR,GEPARD,CIWS->650;default->0;};
            if(range>0&&u.pos.distanceToSqr(p)<range*range)threat+=range>1000?3:2;
            if(threat>=8)return 8;
        }
        return threat;
    }
    private static boolean open(ServerLevel l,int zone,RoadEdge e){
        return e!=null&&e.usable()&&e.state!=RoadEdge.FERRY&&!CampaignRoads.undoing(zone)&&CampaignRoadData.get(l).build[zone];
    }
    private static boolean good(CampaignCityData cd,Set<Integer> taken,RoadEdge e,RoadLine line,int i){
        return i>=0&&i<line.n&&RoadKind.built(line.kind[i])&&CampaignRoadBuilder.isDone(e,i/RoadSection.SECTION)
            &&taken.contains(nearest(cd,line.x[i],line.z[i]));
    }
    private static int[] snap(ServerLevel l,BlockPos p,int radius){
        // nearest() also sees planned spans. Search other built spans if the nearest one is unfinished.
        var cd=CampaignCityData.get(l);var taken=CampaignSiegeData.get(l).taken;
        if(!taken.contains(nearest(cd,p.getX(),p.getZ())))return null;
        int[] near=CampaignRoadQuery.nearest(l,p.getX(),p.getZ(),radius+1e-5);
        if(near==null)return null;
        var edge=CampaignRoadQuery.graph(l,near[5]).edge(near[3]);
        if(open(l,near[5],edge)&&good(cd,taken,edge,CampaignRoads.builder(near[5]).line(edge),near[4]))return near;
        long best=(long)radius*radius+1;int[] result=null;
        for(int z=0;z<CampaignRoadData.ZONES;z++){
            RoadGraph graph=CampaignRoadQuery.graph(l,z);if(graph==null)continue;
            for(RoadEdge e:graph.edges){
                if(!open(l,z,e)||e.done.length==0)continue;
                var line=CampaignRoads.builder(z).line(e);
                for(int i=0;i<line.n;i++){
                    long dx=line.x[i]-p.getX(),dz=line.z[i]-p.getZ(),d=dx*dx+dz*dz;
                    if(d<best&&good(cd,taken,e,line,i)){
                        best=d;result=new int[]{line.x[i],line.y[i],line.z[i],e.id,i,z};
                    }
                }
            }
        }
        return result;
    }
    private static boolean segment(ServerLevel l,int zone,RoadEdge edge,int a,int b,List<Long> points){
        if(!open(l,zone,edge))return false;
        RoadLine road=CampaignRoads.builder(zone).line(edge);
        var cd=CampaignCityData.get(l);var taken=CampaignSiegeData.get(l).taken;
        int start=a<0?road.n-1:a,end=b<0?road.n-1:b,dir=start<=end?1:-1;
        for(int i=start;;i+=dir){
            if(!good(cd,taken,edge,road,i))return false;
            if(i==end||(i-start)%4==0){
                if(points.size()>=8192)return false;
                points.add(BlockPos.asLong(road.x[i],road.y[i],road.z[i]));
            }
            if(i==end)return true;
        }
    }
    public static long[] route(ServerLevel l,BlockPos start,BlockPos end,boolean toFob){
        if(!CampaignProtection.active(l)||CampaignSiegeData.get(l).taken.isEmpty())return new long[0];
        int[] a=snap(l,start,256),b=snap(l,end,toFob?64:256);
        if(a==null||b==null||a[5]!=b[5])return new long[0];
        int z=a[5];var g=CampaignRoadQuery.graph(l,z);RoadEdge first=g.edge(a[3]),last=g.edge(b[3]);
        List<Long> direct=new ArrayList<>();
        if(first==last&&segment(l,z,first,a[4],b[4],direct))return pack(direct);
        var seen=new HashSet<Integer>();var todo=new ArrayDeque<LogisticRoadStep>();
        for(int v:new int[]{first.a,first.b}){
            List<Long> path=new ArrayList<>();
            if(segment(l,z,first,a[4],v==first.a?0:-1,path)&&seen.add(v))todo.add(new LogisticRoadStep(v,path));
        }
        while(!todo.isEmpty()){
            var step=todo.removeFirst();int v=step.vertex();
            if(v==last.a||v==last.b){
                var path=new ArrayList<>(step.points());
                if(segment(l,z,last,v==last.a?0:-1,b[4],path))return pack(path);
            }
            for(var e:g.edgesOf(v)){
                int next=e.other(v);if(seen.contains(next)||e==first||e==last)continue;
                var path=new ArrayList<>(step.points());
                if(segment(l,z,e,e.a==v?0:-1,e.a==v?-1:0,path)){
                    seen.add(next);todo.add(new LogisticRoadStep(next,path));
                }
            }
        }
        return new long[0];
    }
    private static long[] pack(List<Long> points){
        long[] route=new long[points.size()];for(int i=0;i<route.length;i++)route[i]=points.get(i);
        return route;
    }
    public static boolean passable(ServerLevel l,long cell){
        if(l==null||!CampaignProtection.active(l))return false;
        BlockPos p=BlockPos.of(cell);
        // While a zone is being undone its old pavement index survives until the journal drains.
        // Use the same eligibility as dispatch, but retain constant-time mask probes for moving trucks.
        var roads=CampaignRoadData.get(l);
        for(int zone=0;zone<CampaignRoadData.ZONES;zone++){
            if(roads.graphs[zone]==null||!roads.build[zone]||CampaignRoads.undoing(zone))continue;
            var index=CampaignRoads.builder(zone);
            if(index.built.test(p.getX(),p.getZ())||index.bridges.test(p.getX(),p.getZ()))
                return friendly(l,p.getX(),p.getZ());
        }
        return false;
    }
}
