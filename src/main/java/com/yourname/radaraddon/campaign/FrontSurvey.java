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
    private final Map<Long,Integer> highest=new HashMap<>();
    private final FrontJournal job;
    private final int x,z;
    private int rail, node, column, block;
    private int min=Integer.MAX_VALUE, max=Integer.MIN_VALUE;
    private int base=Integer.MIN_VALUE, entrance, exit;
    private boolean checked, blocked;
    boolean defer;
    int missingX,missingZ;

    FrontSurvey(FrontStrip strip,FrontPiece part) {
        this.part=part; this.strip=strip;
        job=new FrontJournal(strip.id,strip.index,strip.side,part.part());
        Set<Long> seen=new HashSet<>();
        for(var b:part.blocks()){
            if(seen.add(key(b)))columns.add(b);
            if(part.level())highest.merge(key(b),b.dy(),Math::max);
        }
        FrontBlock middle=columns.get(columns.size()/2);
        x=part.post()==null?middle.x():part.post().x();
        z=part.post()==null?middle.z():part.post().z();
        missingX=x;missingZ=z;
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

    private int along(FrontBlock b){
        int dx=b.x()-x,dz=b.z()-z;
        return strip.edge.major(dx,dz)==0 ? strip.side*strip.edge.minor(dx,dz) : 0;
    }

    // A skipped earlier piece is marked done too. Require the actual row of boards
    // and a clear passage before allocating any building writes.
    private boolean connected(ServerLevel level){
        BlockPos previous=null;
        for(var step:FrontPlan.approach(strip.edge,strip.index,strip.side)){
            int u=step.x(),v=step.z();
            var c=CampaignVillages.chunk(level,u,v);
            if(c==null){defer=true;return false;}
            int top=CampaignVillages.surface(level,u,v);
            if(top==Integer.MIN_VALUE){defer=true;return false;}
            BlockPos p=new BlockPos(u,top-1,v);
            if(!c.getBlockState(p).equals(CampaignCityBuild.state("minecraft:"+step.state()))
                    ||!c.getBlockState(p.above()).isAir()||!c.getBlockState(p.above(2)).isAir())return false;
            if(previous!=null && p.getY()!=previous.getY()){
                if(Math.abs(previous.getY()-p.getY())>1)return false;
                // A step needs one extra clear block above its lower end.
                BlockPos low=previous.getY()<p.getY()?previous:p;
                if(!clearHead(level,low))return false;
            }
            previous=p;
        }
        if(previous==null)return false;
        var e=strip.edge;
        if(previous.getX()!=x-e.x(0,strip.side*7) || previous.getZ()!=z-e.z(0,strip.side*7))return false;
        entrance=previous.getY();
        int u=x+e.x(0,strip.side*7), v=z+e.z(0,strip.side*7);
        var c=CampaignVillages.chunk(level,u,v);
        int top=CampaignVillages.surface(level,u,v);
        if(c==null || top==Integer.MIN_VALUE){defer=true;return false;}
        BlockPos rear=new BlockPos(u,top-1,v);
        if(!soil(c.getBlockState(rear)) || !grass(c.getBlockState(rear.above()))
                || !grass(c.getBlockState(rear.above(2))))return false;
        exit=rear.getY();
        base=FrontPlan.foundation(min,max,entrance,exit);
        return base!=Integer.MIN_VALUE && (base-1<=entrance || clearHead(level,previous))
                && (base-1<=exit || clearHead(level,rear));
    }
    private boolean clearHead(ServerLevel level,BlockPos floor) {
        BlockState above=CampaignVillages.state(level,floor.above(3));
        if(above==null){defer=true;return false;}
        return above.isAir();
    }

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
    static boolean foliage(BlockState b){
        return b.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock
            && !b.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)
            && b.getFluidState().isEmpty() && !b.hasBlockEntity();
    }
    // Only the vertical stem directly below a natural crown, with soil below.
    private static boolean stem(BlockState b){
        return b.is(BlockTags.LOGS) && b.hasProperty(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)
            && b.getValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS)==net.minecraft.core.Direction.Axis.Y
            && !b.hasBlockEntity() && b.getFluidState().isEmpty();
    }
    static boolean canClear(ServerLevel l,CampaignSavedData d,BlockPos p,BlockState b,boolean drill){
        return CampaignVillages.replaceable(l,d,p,foliage(b)||stem(b)?Blocks.AIR.defaultBlockState():b,drill);
    }
    static boolean grass(BlockState b){
        return CampaignVillages.soft(b) && (b.isAir()||b.is(Blocks.GRASS)||b.is(Blocks.FERN)
                ||b.is(Blocks.TALL_GRASS)||b.is(Blocks.LARGE_FERN)||b.is(Blocks.SNOW)
                ||b.is(Blocks.DEAD_BUSH)||b.is(BlockTags.SMALL_FLOWERS));
    }

    // The map may have acquired a third city at a former junction. Never spill over its side.
    static boolean inDistrict(CampaignSavedData d,CampaignCityData cd,FrontEdge edge,int side,int x,int z) {
        if(edge.drill()){
            int k=edge.major(x,z);
            return k>=edge.lo() && k<edge.hi() && (edge.minor(x,z)-edge.at(k))*side>0;
        }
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
            // The boundary itself may be outside the loaded area. Check the
            // actual footprint (including adjacent water) in the column loop.
            if(!safeSite(l,d,cd))return reject();
            checked=true;
        }
        if(!railClear(l,until))return false;
        if(blocked)return true;
        for(;column<columns.size();column++){
            if(System.nanoTime()>=until)return false;
            FrontBlock b=columns.get(column);
            int u=b.x(),v=b.z();
            if(!loaded(l,u,v)){missingX=u;missingZ=v;return later();}
            int top=CampaignVillages.surface(l,u,v);
            if(top==Integer.MIN_VALUE)return later();
            int h=top-1;
            if(h<l.getMinBuildHeight()+(strip.edge.drill()?2:5) || h+14>=l.getMaxBuildHeight()
                    ||!l.getWorldBorder().isWithinBounds(new BlockPos(u,h,v))
                    ||!inDistrict(d,cd,strip.edge,strip.side,u,v)||(strip.edge.drill()?CampaignTerrain.drillProtected(l,u,v):CampaignTerrain.protectedArea(l,u,v))
                    ||CampaignVillages.forbidden(l,d,u,v))return reject();
            var chunk=CampaignVillages.chunk(l,u,v);
            if(chunk==null)return later();
            if(chunk.getBlockState(new BlockPos(u,h,v)).is(Blocks.SNOW))h--;
            int tip=h;
            if(stem(chunk.getBlockState(new BlockPos(u,h,v)))){
                if(!foliage(chunk.getBlockState(new BlockPos(u,h+1,v))))return reject();
                while(h>l.getMinBuildHeight()+4 && tip-h<18 && stem(chunk.getBlockState(new BlockPos(u,h,v))))h--;
                if(tip-h<3 || !soil(chunk.getBlockState(new BlockPos(u,h,v))))return reject();
            }
            min=Math.min(h,min);max=Math.max(h,max);
            if(max-min>(part.level()?3:5))return reject();
            int low=part.level()?(Math.abs(along(b))>=5?-4:-2):part.part()==13||part.part()==14?0:-3;
            int high=part.level()?(Math.abs(u-x)<=1&&Math.abs(v-z)<=1?11:8):3;
            for(int y=Math.max(high,tip-h);y>=low;y--){
                BlockPos p=new BlockPos(u,h+y,v);
                BlockState current=chunk.getBlockState(p);
                // A flat test world can have bedrock just below the boards. The
                // write check still forbids cutting bedrock or leaving build height.
                if(strip.edge.drill() && y<0 && (p.getY()<l.getMinBuildHeight() || current.is(Blocks.BEDROCK)))continue;
                if(!(y>0?grass(current)||foliage(current)||h+y<=tip&&stem(current):soil(current))||CampaignVillageData.get(l).owned.contains(p.asLong()))return reject();
                if(y>0&&!current.isAir()){
                    if(!canClear(l,d,p,current,strip.edge.drill()))return reject();
                    job.writes.add(new CampaignVillageWrite(p,current,Blocks.AIR.defaultBlockState(),false));
                }
            }
            // Do not breach an adjacent wet column or dig through a buried fixture.
            if(low<0)for(int dir=0;dir<4;dir++){
                int nx=u+(dir==0?1:dir==1?-1:0), nz=v+(dir==2?1:dir==3?-1:0);
                var next=CampaignVillages.chunk(l,nx,nz);
                if(next==null)return later();
                for(int y=Math.min(low,-2);y<=1;y++){
                    var adjacent=next.getBlockState(new BlockPos(nx,h+y,nz));
                    if(!adjacent.getFluidState().isEmpty()||adjacent.hasBlockEntity())return reject();
                }
            }
            heights.put(key(b),h);
        }
        if(part.level() && base==Integer.MIN_VALUE){
            if(System.nanoTime()>=until)return false;
            if(part.post()==null)base=max;
            else if(!connected(l))return reject();
        }
        for(;block<part.blocks().size();block++){
            if(System.nanoTime()>=until)return false;
            var b=part.blocks().get(block);
            int top=heights.get(key(b)), floor=part.level()?base:top;
            if(part.post()!=null)floor=FrontPlan.passageFloor(base,entrance,exit,along(b))+1;
            if(part.level()&&b.dy()==-1)for(int y=top;y<floor-1;y++)
                if(!write(l,d,b,y,top,Blocks.COBBLESTONE.defaultBlockState()))return true;
            if(!write(l,d,b,floor+b.dy(),top,CampaignCityBuild.state("minecraft:"+b.state())))return true;
            // A descending open-air step must not inherit a cap of uncut soil.
            if(part.level() && b.dy()==highest.get(key(b)))for(int y=top;y>floor+b.dy();y--)
                if(!write(l,d,b,y,top,Blocks.AIR.defaultBlockState()))return true;
        }
        return true;
    }

    private boolean write(ServerLevel l,CampaignSavedData d,FrontBlock b,int y,int h,BlockState target) {
        BlockPos p=new BlockPos(b.x(),y,b.z());
        if(l.isOutsideBuildHeight(p)){reject();return false;}
        var old=CampaignVillages.state(l,p);
        if(old==null){later();return false;}
        if(!(y<=h?soil(old):grass(old)||foliage(old)||stem(old))){reject();return false;}
        if(y>h&&!old.isAir())old=Blocks.AIR.defaultBlockState(); // cleared first
        if(old.equals(target))return true;
        if(!CampaignVillages.replaceable(l,d,p,old,strip.edge.drill())){reject();return false;}
        job.writes.add(new CampaignVillageWrite(p,old,target,false));
        return true;
    }
    FrontJournal finish(){
        if(blocked||defer||job.writes.isEmpty()||job.writes.size()>2048)return null;
        if(part.post()!=null){
            job.site=FrontSite.plan(strip,part,base,job.writes);
            if(job.site==null)return null;
        }
        return job;
    }
}
