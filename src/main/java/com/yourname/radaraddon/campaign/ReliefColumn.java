package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Road deliveries share the convoy lifecycle, including its ownership and hull checks. */
final class ReliefColumn {
    static boolean clear(ServerLevel l,Vec3 p){
        var box=new net.minecraft.world.phys.AABB(p.x-5,p.y+.1,p.z-5,p.x+5,p.y+7,p.z+5);
        if(!l.getWorldBorder().isWithinBounds(box))return false;
        for(int dx=-5;dx<=5;dx++)for(int dz=-5;dz<=5;dz++){
            var q=net.minecraft.core.BlockPos.containing(p.x+dx,p.y,p.z+dz);
            var chunk=l.getChunkSource().getChunkNow(q.getX()>>4,q.getZ()>>4);
            if(chunk==null || !l.isPositionEntityTicking(q))return false;
            int floor=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,q.getX()&15,q.getZ()&15);
            if(floor<q.getY()-1 || floor>q.getY() || !chunk.getBlockState(q.atY(floor)).getFluidState().isEmpty())return false;
        }
        return l.noCollision(box) && l.getEntities(null,box).isEmpty();
    }
    static void request(ServerLevel l,CampaignSavedData d,CampaignNode n){
        boolean damaged=n.disabled || n.pacRepairAt>=0 || n.pacEmptyAt>=0;
        if(!damaged){n.relief=-1;return;}
        if(n.relief==-1){n.relief=d.clock+6000;d.setDirty();}
        if(n.relief<0 || d.clock<n.relief || !CampaignBudget.room())return;
        n.relief=send(l,d,n.zone,n.pos,n.id,400)==null?d.clock+1200:-2;d.setDirty();
    }
    static CampaignConvoy send(ServerLevel l,CampaignSavedData d,int zone,Vec3 dest,int mission,int limit){
        var data=CampaignConvoyData.get(l);
        if(data.readOnly() || zone<0 || zone>=d.zoneCount())return null;
        data.convoys.removeIf(c->c.alive()==0 && c.vehicles.stream().allMatch(v->v.unit.shipId==0 && v.build==null));
        if(data.convoys.size()>=2)return null;
        var roads=CampaignRoadData.get(l);
        var g=roads.graphs[zone];
        if(g==null || !roads.build[zone] || CampaignRoads.undoing(zone))return null;
        CampaignConvoy c=new CampaignConvoy();
        double best=limit+1;
        RoadLine pick=null;
        for(var e:g.edges){
            if(!e.usable() || e.state==RoadEdge.FERRY || e.blockedSections>0)continue;
            var line=CampaignRoads.builder(zone).line(e);
            if(line.n<320 || line.n>65536)continue;
            for(int j=0;j<line.n;j+=32){
                double distance=Math.hypot(line.x[j]-dest.x,line.z[j]-dest.z);
                if(distance>=best)continue;
                boolean reverse=j<line.n/2;
                int start=reverse?line.n-1-CampaignConvoyRules.LEAD:CampaignConvoyRules.LEAD;
                if(Math.abs(j-start)<128 || Math.hypot(line.x[start]-dest.x,line.z[start]-dest.z)<limit+100)continue;
                best=distance;pick=line;c.reverse=reverse;c.zone=zone;c.edge=e.id;
            }
        }
        if(pick==null || best>limit)return null;
        c.mission=mission;c.x=new int[pick.n];c.y=new int[pick.n];c.z=new int[pick.n];
        for(int j=0;j<pick.n;j++){
            int k=c.roadIndex(j);c.x[j]=pick.x[k];c.y[j]=pick.y[k];c.z[j]=pick.z[k];
        }
        for(int rank=0;rank<2;rank++){
            int sample=CampaignConvoyRules.LEAD-rank*CampaignConvoyRules.GAP;
            var u=new CampaignUnit(UUID.randomUUID(),d.allocate(),0,0,CampaignKind.TRUCK,c.point(sample));
            u.blueprint="radaraddon:truck";u.task="CONVOY";u.ammo=0;u.decoys=0;u.radiating=false;
            c.vehicles.add(new CampaignConvoyVehicle(u,sample));
        }
        data.convoys.add(c);data.setDirty();d.setDirty();return c;
    }
    static boolean reached(CampaignConvoy c,Vec3 dest,double r){
        for(var v:c.vehicles)if(v.unit.alive() && CampaignFront.flat(v.unit.pos,dest)<=r)return true;
        return false;
    }
    static void retire(CampaignConvoy c){
        for(var v:c.vehicles){v.unit.hp=0;v.unit.destroyed=true;}
    }
    static void delivery(ServerLevel l,CampaignSavedData d,CampaignConvoy c){
        var n=d.nodes.get(c.mission);
        if(n==null || n.occupied>=0 || n.relief!=-2){retire(c);return;}
        if(!reached(c,n.pos,400))return;
        long now=d.clock;
        if(n.pacRepairAt>now)n.pacRepairAt=now+(n.pacRepairAt-now)/2;
        if(n.recoverAt>now)n.recoverAt=now+(n.recoverAt-now)/2;
        if(n.pacEmptyAt>=0)n.pacEmptyAt=Math.max(0,n.pacEmptyAt-Math.max(0,n.pacEmptyAt+CampaignPacCycle.RELOAD-now)/2);
        n.relief=-3;retire(c);d.setDirty();
    }
}
