package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundRoadNet;
import com.yourname.radaraddon.campaign.city.CityPlan.House;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

public final class TacticalBuildingScorer {
    private TacticalBuildingScorer(){}
    private static final class Routes {
        final GroundRoadNet roads=new GroundRoadNet();
        long refresh;
        int cursor;
    }
    private static final Map<SiegeHouses,Routes> ROUTES=new WeakHashMap<>();
    private static SiegeHouses index(int town){
        var f=CampaignCitySiege.buildingIndex(town);
        return f==null?null:f.getNow(null);
    }
    public static boolean reserved(int town,int x,int z){
        var map=index(town);
        if(map==null || map.street(x,z)!=null)return true;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)
            if(map.at(x+i,z+j)!=null)return true;
        return false;
    }

    public static Vec3 run(ServerLevel l,int town,Vec3 from,Vec3 goal){
        var map=index(town);
        if(map==null)return null;
        Vec3 dir=goal.subtract(from).multiply(1,0,1).normalize();
        Vec3 mid=from.add(dir.scale(14));
        for(int i=0;i<=16;i++){
            int side=(i+1)/2*(i%2==0?1:-1);
            int x=(int)Math.floor(mid.x+dir.z*side),z=(int)Math.floor(mid.z-dir.x*side);
            Integer y=map.street(x,z);
            if(y!=null && l.hasChunkAt(new BlockPos(x,y,z)))return new Vec3(x+.5,y+1,z+.5);
        }
        Routes r=ROUTES.computeIfAbsent(map,k->new Routes());
        if(l.getGameTime()>=r.refresh){
            r.refresh=l.getGameTime()+100;
            r.roads.refresh(l,CampaignCitySiege.zoneOf(town));
        }
        var lines=r.roads.graph.edgeLines;
        Vec3 pick=null;
        double best=81;
        for(int i=0;i<Math.min(16,lines.size());i++){
            double[] line=lines.get(Math.floorMod(r.cursor++,lines.size()));
            for(int j=2;j<line.length && j<512;j+=2){
                double x=line[j-2],z=line[j-1],u=line[j]-x,v=line[j+1]-z;
                double t=Math.max(0,Math.min(1,((mid.x-x)*u+(mid.z-z)*v)/Math.max(1,u*u+v*v)));
                double dx=x+t*u-mid.x,dz=z+t*v-mid.z,d=dx*dx+dz*dz;
                if(d<best){best=d;pick=mid.add(dx,0,dz);}
            }
        }
        return pick;
    }

    public static HouseRooms rooms(ServerLevel l,int town,House h){
        var map=index(town);
        return map==null || h==null || !map.ids.containsKey(h)?null:new RadioInterior(l,h,map);
    }
    public static double score(double height,double sight,double choke,double defense){
        return .30*height+.30*sight+.25*choke+.15*defense;
    }
    /** At most three local candidates and three exterior sight lines each. */
    public static House choose(ServerLevel l,int town,Vec3 goal,Vec3 threat,House skip){
        var m=index(town);
        if(m==null)return null;
        House best=null;
        double high=-1;
        Set<House> tried=new HashSet<>();
        for(int i=0;i<32 && tried.size()<3;i++){
            double a=i*2.39996, radius=5+i*.85;
            House h=m.at((int)Math.floor(goal.x+radius*Math.cos(a)),(int)Math.floor(goal.z+radius*Math.sin(a)));
            if(h==null || h==skip || !m.openings.containsKey(h) || !l.hasChunkAt(new BlockPos(h.doorX,h.doorY,h.doorZ)) || !tried.add(h))continue;
            var panes=m.openings.get(h);
            int visible=0,roads=0,doors=0;
            int[] r=h.rect;
            for(int j=0;j<3;j++){
                BlockPos p=panes.get(j*panes.size()/3);
                Vec3 face=Vec3.atCenterOf(p).add(Integer.compare(2*p.getX(),r[0]+r[2]),0,Integer.compare(2*p.getZ(),r[1]+r[3]));
                if(SoldierBrainGoal.windowVisible(l,face,j==0?goal.add(0,1,0):threat.add(0,1,j==1?6:-6)))visible++;
            }
            for(int j=-6;j<=6;j+=3){
                if(m.street(h.outX+j,h.outZ)!=null)roads++;
                if(m.street(h.outX,h.outZ+j)!=null)roads++;
                for(int k=0;k<2;k++){
                    BlockPos p=new BlockPos(h.doorX+(k==0?j:0),h.doorY,h.doorZ+(k==1?j:0));
                    if(l.hasChunkAt(p) && l.getBlockState(p).getBlock() instanceof DoorBlock)doors++;
                }
            }
            double value=score(Math.min(1,h.height/12.),visible/3.,roads/10.,
                1./Math.max(1,doors-1+Math.min(r[2]-r[0],r[3]-r[1])*.06));
            if(value>high){high=value;best=h;}
        }
        return best;
    }
    public static List<BlockPos> walls(ServerLevel l,House h){
        var list=new ArrayList<BlockPos>();
        int[] r=h.rect;
        for(int i=0;i<4;i++)for(int j=1;j<=4;j++){
            int x=i<2?r[i*2]:r[0]+(r[2]-r[0])*j/5,z=i>=2?r[(i-2)*2+1]:r[1]+(r[3]-r[1])*j/5;
            BlockPos p=new BlockPos(x,h.doorY,z);
            if(l.hasChunkAt(p) && l.getBlockState(p).isSolidRender(l,p))list.add(p);
        }
        return list;
    }
}
