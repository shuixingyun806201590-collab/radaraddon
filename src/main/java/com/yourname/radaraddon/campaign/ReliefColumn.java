package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.road.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;

/** Road deliveries share the convoy lifecycle, including its ownership and hull checks. */
final class ReliefColumn {
    /** RoadLine.y is the first free block. Only use loaded, fully supported, unoccupied pavement. */
    static Vec3 safePose(ServerLevel l,Vec3 road,AABB hull,Vec3 center,long id){
        Vec3 dest=ConvoyProgress.pose(road,hull,center);
        if(dest==null)return null;
        AABB box=hull.move(dest.subtract(center)).inflate(.1,0,.1);
        if(!l.getWorldBorder().isWithinBounds(box) || box.maxY>=l.getMaxBuildHeight())return null;
        // Include a collision-query margin before touching the level. Never load terrain for recovery.
        int x0=(int)Math.floor(box.minX),x1=(int)Math.floor(box.maxX);
        int z0=(int)Math.floor(box.minZ),z1=(int)Math.floor(box.maxZ);
        for(int x=x0-2;x<=x1+2;x++)for(int z=z0-2;z<=z1+2;z++){
            BlockPos below=new BlockPos(x,(int)road.y-1,z);
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null || !l.isPositionEntityTicking(below))return null;
            if(x<x0 || x>x1 || z<z0 || z>z1)continue;
            var floor=chunk.getBlockState(below);
            if(!floor.getFluidState().isEmpty() || !floor.isFaceSturdy(l,below,net.minecraft.core.Direction.UP)
                    || !chunk.getBlockState(below.above()).getFluidState().isEmpty())return null;
        }
        var clearance=box.inflate(1);
        if(!l.noCollision(box) || !l.getEntities(null,clearance).isEmpty())return null;
        for(Object other:VsPhysics.allShips(l)){
            if(VsPhysics.shipId(other)==id)continue;
            var occupied=VsPhysics.worldBounds(other);
            if(occupied!=null && occupied.intersects(clearance))return null;
        }
        return dest;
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
