package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.vs2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.*;

/** Server thread only. One level snapshot every five ticks, with local traffic buckets. */
final class HeliSpace implements HeliTerrain {
    private static final Map<ServerLevel,HeliSpace> levels=new IdentityHashMap<>();
    private final Map<Long,List<HeliTraffic>> grid=new HashMap<>();
    private final Map<Long,Double> heights=new HashMap<>();
    private final ServerLevel level;
    private long scan=-100, tick=-1;
    private int reads, plans;
    private HeliSpace(ServerLevel level){this.level=level;}
    static void clear(){levels.clear();}
    static HeliSpace of(ServerLevel l){
        HeliSpace s=levels.computeIfAbsent(l,HeliSpace::new);
        long now=l.getGameTime();
        if(now!=s.tick){s.tick=now;s.reads=s.plans=0;}
        if(now-s.scan>=5 || now<s.scan){
            s.scan=now;s.heights.clear();s.grid.clear();
            for(Object other:VsPhysics.allShips(l)){
                if(!VS2ReflectionHelper.isShipInDimension(other,l))continue;
                var at=VsPhysics.worldPos(other);
                if(at==null)continue;
                s.grid.computeIfAbsent(key(cell(at.x),cell(at.z)),k->new ArrayList<>()).add(
                    new HeliTraffic(VsPhysics.shipId(other),TacSense.v(at),TacSense.v(VsPhysics.pointVelocity(other,at)),TacSense.radius(other)));
            }
        }
        return s;
    }
    boolean reserve(){return plans++<3;}
    private static long key(int x,int z){return ((long)x<<32) ^ (z&0xffffffffL);}
    private static int cell(double x){return (int)Math.floor(x/160);}
    public double height(double x,double z){
        int ix=(int)Math.floor(x),iz=(int)Math.floor(z);
        long k=key(ix,iz);
        Double v=heights.get(k);
        if(v!=null)return v;
        if(++reads>5500)return Double.NaN;
        BlockPos col=new BlockPos(ix,0,iz);
        double h=CampaignChunks.loaded(level,col)?level.getHeight(Heightmap.Types.MOTION_BLOCKING,ix,iz):Double.NaN;
        heights.put(k,h);return h;
    }
    TacV traffic(long id,long exclude,double radius,TacPicture p){
        double closest=Double.MAX_VALUE;
        TacV sum=TacV.ZERO;
        int cx=cell(p.pos.x),cz=cell(p.pos.z);
        for(int x=cx-1;x<=cx+1;x++)for(int z=cz-1;z<=cz+1;z++){
            List<HeliTraffic> others=grid.get(key(x,z));
            if(others==null)continue;
            for(HeliTraffic other:others){
                if(other.id()==id || other.id()==exclude)continue;
                TacV pos=other.pos().add(other.velocity().scale((tick-scan)*.05));
                TacV rel=p.pos.sub(pos),dv=p.vel.sub(other.velocity());
                double gap=radius+other.radius(), dist=rel.len();
                if(dist>160)continue;
                if(dist-gap<closest){
                    closest=dist-gap;p.hasNear=true;p.npos=pos;p.nvel=other.velocity();p.nearGap=gap;
                }
                sum=sum.add(HeliFlight.yieldTo(id,other.id(),rel,dv,gap));
            }
        }
        return sum.len()>20?sum.unit().scale(20):sum;
    }
}
