package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Resolve one small piece against real, already present terrain before touching any of it. */
final class FrontSurvey {
    private final FrontStrip strip;
    private final FrontPiece part;
    private final List<FrontBlock> columns=new ArrayList<>();
    private final Map<Long,Integer> heights=new HashMap<>();
    private final FrontJournal job;
    private final int x,z;
    private int rail, node, column, block;
    private int min=Integer.MAX_VALUE, max=Integer.MIN_VALUE;
    private boolean checked, blocked;
    boolean defer;

    FrontSurvey(FrontStrip strip,FrontPiece part) {
        this.part=part; this.strip=strip;
        job=new FrontJournal(strip.id,strip.index,strip.side,part.part());
        Set<Long> seen=new HashSet<>();
        for(var b:part.blocks())if(seen.add(key(b)))columns.add(b);
        FrontBlock middle=columns.get(columns.size()/2);
        x=middle.x(); z=middle.z();
    }
    private static long key(FrontBlock b){return ((long)b.x()<<32) ^ (b.z()&0xffffffffL);}
    static boolean loaded(ServerLevel l,int x,int z) {
        // Covers shape and fluid neighbour updates near a chunk corner as well as the block itself.
        for(int cx=(x-2)>>4;cx<=(x+2)>>4;cx++)for(int cz=(z-2)>>4;cz<=(z+2)>>4;cz++)
            if(CampaignVillages.chunk(l,cx<<4,cz<<4)==null)return false;
        return true;
    }
    private boolean reject(){blocked=true;return true;}
    private boolean later(){defer=true;return true;}

    private boolean safeSite(ServerLevel l,CampaignSavedData d,CampaignCityData cd){
        for(var n:d.nodes.values())if(Math.hypot(n.pos.x-x,n.pos.z-z)<230)return false;
        for(int i=0;i<cd.state.length;i++)
            if(cd.vertex(i)&&Math.hypot(cd.x[i]-x,cd.z[i]-z)<cd.radius[i]+100)return false;
        for(var site:CampaignVillageData.get(l).sites.values()){
            var a=BlockPos.of(site.anchor);
            if(Math.hypot(a.getX()-x,a.getZ()-z)<115)return false;
        }
        return true;
    }
    private boolean railClear(ServerLevel l,long until) {
        var lines=CampaignRailData.get(l).lines;
        while(rail<lines.size()){
            var line=lines.get(rail);
            if(line.state==CampaignRailData.BUILDING||line.state==CampaignRailData.BUILT){
                int[] p=line.nodes;
                while(node+4<p.length){
                    if(System.nanoTime()>=until)return false;
                    int i=node, prev=Math.max(0,i-5);node+=5;
                    double dx=p[prev]-p[i],dz=p[prev+1]-p[i+1],u=x-p[i],v=z-p[i+1];
                    double t=Math.max(0,Math.min(1,(dx*u+dz*v)/Math.max(1,dx*dx+dz*dz)));
                    if(Math.hypot(u-dx*t,v-dz*t)<35)return reject();
                }
            }
            node=0;rail++;
        }
        return true;
    }
    static boolean soil(BlockState b) {
        return (b.is(Blocks.GRASS_BLOCK)||b.is(Blocks.DIRT)||b.is(Blocks.COARSE_DIRT)
            ||b.is(Blocks.PODZOL)||b.is(Blocks.MYCELIUM)||b.is(Blocks.ROOTED_DIRT)
            ||b.is(Blocks.STONE)||b.is(Blocks.GRAVEL)||b.is(Blocks.CLAY)||b.is(Blocks.SAND)
            ||b.is(Blocks.RED_SAND)||b.is(Blocks.TERRACOTTA)||b.is(Blocks.SNOW_BLOCK))
            &&b.getFluidState().isEmpty()&&!b.hasBlockEntity();
    }
    static boolean grass(BlockState b){
        return CampaignVillages.soft(b) && (b.isAir()||b.is(Blocks.GRASS)||b.is(Blocks.FERN)
                ||b.is(Blocks.TALL_GRASS)||b.is(Blocks.LARGE_FERN)||b.is(Blocks.SNOW)
                ||b.is(Blocks.DEAD_BUSH)||b.is(BlockTags.SMALL_FLOWERS));
    }

    // The map may have acquired a third city at a former junction. Never spill over its side.
    static boolean inDistrict(CampaignSavedData d,CampaignCityData cd,FrontEdge edge,int side,int x,int z) {
        int own=edge.town(side), zone=own%CampaignCityData.ZONES;
        if(zone>=d.regions.size() || !d.regions.get(zone).contains(x,z))return false;
        double dx=x-cd.x[own],dz=z-cd.z[own],nearest=dx*dx+dz*dz;
        for(int i=zone;i<cd.state.length;i+=CampaignCityData.ZONES)if(i!=own&&cd.vertex(i)){
            dx=x-cd.x[i];dz=z-cd.z[i];
            if(dx*dx+dz*dz<=nearest)return false;
        }
        return true;
    }

    /** Budget exhaustion yields. A missing chunk defers this strip. Unsafe terrain skips just this piece. */
    boolean step(ServerLevel l,CampaignSavedData d,CampaignCityData cd,long until) {
        if(!checked) {
            if(!loaded(l,x,z))return later();
            int axial=strip.edge.major(x,z),cross=strip.edge.at(axial);
            int u=strip.edge.x(axial,cross), v=strip.edge.z(axial,cross);
            int shore=CampaignVillages.surface(l,u,v);
            if(shore==Integer.MIN_VALUE)return later();
            var surface=CampaignVillages.state(l,new BlockPos(u,shore-1,v));
            if(surface==null)return later();
            if(!surface.getFluidState().isEmpty()||!safeSite(l,d,cd))return reject();
            checked=true;
        }
        if(!railClear(l,until))return false;
        if(blocked)return true;
        for(;column<columns.size();column++){
            if(System.nanoTime()>=until)return false;
            FrontBlock b=columns.get(column);
            int u=b.x(),v=b.z();
            if(!loaded(l,u,v))return later();
            int top=CampaignVillages.surface(l,u,v);
            if(top==Integer.MIN_VALUE)return later();
            int h=top-1;
            if(h<l.getMinBuildHeight()+5 || h+14>=l.getMaxBuildHeight()
                    ||!l.getWorldBorder().isWithinBounds(new BlockPos(u,h,v))
                    ||!inDistrict(d,cd,strip.edge,strip.side,u,v)||CampaignTerrain.protectedArea(l,u,v)
                    ||CampaignVillages.forbidden(l,d,u,v))return reject();
            var chunk=CampaignVillages.chunk(l,u,v);
            if(chunk==null)return later();
            if(chunk.getBlockState(new BlockPos(u,h,v)).is(Blocks.SNOW))h--;
            min=Math.min(h,min);max=Math.max(h,max);
            if(max-min>(part.level()?3:5))return reject();
            int low=part.level()?-2:part.part()==13||part.part()==14?0:-3;
            for(int y=low;y<=(part.level()?8:3);y++){
                BlockPos p=new BlockPos(u,h+y,v);
                BlockState current=chunk.getBlockState(p);
                if(!(y>0?grass(current):soil(current))||CampaignVillageData.get(l).owned.contains(p.asLong()))return reject();
                if(y>0&&!current.isAir()){
                    if(!CampaignVillages.replaceable(l,d,p,current))return reject();
                    job.writes.add(new CampaignVillageWrite(p,current,Blocks.AIR.defaultBlockState(),false));
                }
            }
            // Do not breach an adjacent wet column or dig through a buried fixture.
            if(low<0)for(int dir=0;dir<4;dir++){
                int nx=u+(dir==0?1:dir==1?-1:0), nz=v+(dir==2?1:dir==3?-1:0);
                var next=CampaignVillages.chunk(l,nx,nz);
                if(next==null)return later();
                for(int y=-2;y<=1;y++){
                    var adjacent=next.getBlockState(new BlockPos(nx,h+y,nz));
                    if(!adjacent.getFluidState().isEmpty()||adjacent.hasBlockEntity())return reject();
                }
            }
            heights.put(key(b),h);
        }
        for(;block<part.blocks().size();block++){
            if(System.nanoTime()>=until)return false;
            var b=part.blocks().get(block);
            int top=heights.get(key(b)), floor=part.level()?max:top;
            if(part.level()&&b.dy()==-1)for(int y=top;y<floor-1;y++)
                if(!write(l,d,b,y,top,Blocks.COBBLESTONE.defaultBlockState()))return true;
            if(!write(l,d,b,floor+b.dy(),top,CampaignCityBuild.state("minecraft:"+b.state())))return true;
        }
        return true;
    }

    private boolean write(ServerLevel l,CampaignSavedData d,FrontBlock b,int y,int h,BlockState target) {
        BlockPos p=new BlockPos(b.x(),y,b.z());
        var old=CampaignVillages.state(l,p);
        if(old==null){later();return false;}
        if(!(y<=h?soil(old):grass(old))){reject();return false;}
        if(y>h&&!old.isAir())old=Blocks.AIR.defaultBlockState(); // cleared first
        if(old.equals(target))return true;
        if(!CampaignVillages.replaceable(l,d,p,old)){reject();return false;}
        job.writes.add(new CampaignVillageWrite(p,old,target,false));
        return true;
    }
    FrontJournal finish(){return blocked||defer||job.writes.isEmpty()||job.writes.size()>2048?null:job;}
}
