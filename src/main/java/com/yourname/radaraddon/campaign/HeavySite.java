package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Bounded read-only placement. The centre of the vehicle, not its offset gun mount, is the TAOV origin. */
final class HeavySite {
    static final int RADIUS=19, DROP=36;
    static boolean level(int lo,int hi){return hi>=lo && hi-lo<=2;}
    static boolean outside(double dx,double dz,int radius){return Math.hypot(dx,dz)>=radius+RADIUS+2;}
    static BlockPos near(ServerLevel l,Vec3 at,GroundBlueprint bp,double yaw){
        if(bp==null)return null;
        int reasons=0;
        for(int i=0;i<13;i++){
            double a=i*2.39996,r=i==0?0:22+3*i;
            Vec3 candidate=at.add(Math.cos(a)*r,0,Math.sin(a)*r);
            if(bp.stalker()){
                var pad=CityPatrolPads.column(l,candidate);
                int lift=site(l,candidate,pad,bp,yaw,0);
                if(lift>=0)return pad;
                reasons|=1<<-lift;
                continue;
            }
            var pad=check(l,candidate,bp,yaw,false);
            if(pad!=null)return pad;
        }
        if(bp.stalker()){report(l,at,reasons);return null;}
        RadarAddonMod.LOGGER.info("[HeavySite] patrol {} skipped at {} no loaded clear footprint",bp.name,at);
        return null;
    }
    static BlockPos outskirts(ServerLevel l,int town){return city(l,town,false);}
    static BlockPos roof(ServerLevel l,int town){return city(l,town,true);}
    private static void report(ServerLevel l,Vec3 at,int reasons){
        for(int i=1;i<10;i++)if((reasons&(1<<i))!=0)GroundS50Site.reject(l,at,-i);
    }
    private static int site(ServerLevel l,Vec3 at,BlockPos p,GroundBlueprint bp,double yaw,int min){
        if(p==null)return l.getChunkSource().getChunkNow(((int)Math.floor(at.x))>>4,((int)Math.floor(at.z))>>4)==null
                ? GroundS50Site.CHUNK : GroundS50Site.FOOTING;
        if(GroundTankSpawner.reserved(l,bp,p.getX()+.5,p.getZ()+.5))return GroundS50Site.RESERVED;
        return GroundS50Site.lift(l,Vec3.atBottomCenterOf(p.above()),yaw,min);
    }
    static boolean recheck(ServerLevel l,BlockPos p,double yaw,int height){
        var ground=Vec3.atBottomCenterOf(p);
        if(!p.equals(CityPatrolPads.column(l,ground))){
            GroundS50Site.reject(l,ground,l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null
                    ?GroundS50Site.CHUNK:GroundS50Site.FOOTING);
            return false;
        }
        return GroundS50Site.recheck(l,ground.add(0,1,0),yaw,height);
    }
    private static BlockPos city(ServerLevel l,int town,boolean spider){
        var cd=CampaignCityData.get(l);
        String model=spider?"s50":"n1000";
        GroundBlueprint bp=GroundTankSpawner.blueprint(l,model);
        if(bp==null || spider!=bp.stalker() || CampaignBodies.spawnable("radaraddon:"+model)==null){
            if(spider)GroundS50Site.reject(l,new Vec3(cd.x[town],cd.ey[town],cd.z[town]),GroundS50Site.SCHEMATIC_MISSING);
            RadarAddonMod.LOGGER.warn("[HeavySite] town={} missing or invalid {} blueprint",town,model);
            return null;
        }
        int cx=cd.x[town],cz=cd.z[town],radius=cd.radius[town];
        double angle=0,nearest=Double.POSITIVE_INFINITY;
        for(var p:l.players()){
            Vec3 at=CampaignIntel.playerPos(p);
            double distance=Math.hypot(at.x-cx,at.z-cz);
            if(distance<nearest){nearest=distance;angle=Math.atan2(at.z-cz,at.x-cx);}
        }
        BlockPos ground=null;
        int reasons=0;
        for(int i=0;i<40;i++){
            double a=angle+(spider?i*2.39996:((i&1)==1?1:-1)*((i+1)/2)*.16);
            double r=spider?(radius-18)*Math.sqrt(i/40.0):radius+24+12*(i%3);
            Vec3 point=new Vec3(cx+Math.cos(a)*r,0,cz+Math.sin(a)*r);
            if(!spider && !outside(point.x-cx,point.z-cz,radius))continue;
            var pad=spider?CityPatrolPads.column(l,point):check(l,point,bp,bp.localHeading(),false);
            if(spider){
                int height=site(l,point,pad,bp,bp.localHeading(),DROP);
                if(height<0){reasons|=1<<-height;continue;}
            }
            if(pad==null || GroundTankSpawner.reserved(l,bp,pad.getX()+.5,pad.getZ()+.5))continue;
            ground=pad;
            if(!spider || pad.getY()>cd.ey[town]+4 || i>=12)break;
        }
        if(spider&&ground==null)report(l,new Vec3(cx,cd.ey[town],cz),reasons);
        else if(ground==null)RadarAddonMod.LOGGER.warn("[HeavySite] town={} {} skipped: no loaded, level, unoccupied {}. No heavy slot reserved",
                town,model,spider?"roof/drop column":"outer plain (39x39, slope <=2)");
        else RadarAddonMod.LOGGER.info("[HeavySite] town={} {} pad={} mode={}",town,model,ground,spider?"DROP":"BATTERY");
        return ground;
    }
    static BlockPos check(ServerLevel l,Vec3 at,GroundBlueprint bp,double yaw,boolean drop){
        var p=CityPatrolPads.column(l,at);
        if(p==null)return null;
        if(bp.stalker())return site(l,at,p,bp,yaw,drop?DROP:0)>=0?p:null;
        int low=p.getY(),high=low;
        // Reject artificial roofs before testing the full swept volume. Sparse woods are legal between trees.
        for(int step:new int[]{RADIUS,1})for(int x=-RADIUS;x<=RADIUS;x+=step)for(int z=-RADIUS;z<=RADIUS;z+=step){
            var q=CityPatrolPads.column(l,at.add(x,0,z));
            if(q==null)return null;
            if(step>1){
                var state=l.getBlockState(q);
                if(!(state.is(BlockTags.DIRT)||state.is(BlockTags.SAND)||state.is(BlockTags.BASE_STONE_OVERWORLD)
                        ||state.is(net.minecraft.world.level.block.Blocks.GRAVEL)))return null;
            }
            low=Math.min(low,q.getY());high=Math.max(high,q.getY());
            if(!level(low,high))return null;
        }
        var box=new AABB(new BlockPos(p.getX(),high,p.getZ())).inflate(RADIUS,0,RADIUS).expandTowards(0,Math.max(14,bp.size.getY()+4),0);
        if(box.maxY>=l.getMaxBuildHeight()||VsPhysics.loadedShipsIn(l,box,new long[1],0)!=0
                ||!l.getEntitiesOfClass(LivingEntity.class,box,e->e.isAlive()&&!e.isSpectator()).isEmpty())return null;
        return new BlockPos(p.getX(),high,p.getZ());
    }
}
