package com.yourname.radaraddon.campaign;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;

/** Bounded terrain probes. Never generate/load a chunk to scan it. */
public final class CampaignTerrain {
    private CampaignTerrain(){}
    public static boolean protectedArea(ServerLevel l,double x,double z){
        var spawn=l.getSharedSpawnPos();if(Math.hypot(spawn.getX()-x,spawn.getZ()-z)<3000)return true;
        for(var p:l.getServer().getPlayerList().getPlayers()){var bed=p.getRespawnPosition();if(p.getRespawnDimension()==l.dimension()&&bed!=null&&Math.hypot(bed.getX()-x,bed.getZ()-z)<2000)return true;}
        return com.yourname.radaraddon.strike.StrikeZoneOps.blocked(l,x,z);
    }
    /** 岸舰阵地选址：2500 格内任一方向有开阔海面（生成器噪声判定，不加载区块）。 */
    public static final double COAST_REACH=2500;
    /** 前方 0..600 格（每 120 格一点）最高地表，水面按海平面：已加载区块读高度图，未加载读生成器噪声。岸舰导弹巡航高度用。 */
    public static double floorAhead(ServerLevel l,Vec3 pos,Vec3 toward){
        Vec3 flat=new Vec3(toward.x,0,toward.z);flat=flat.lengthSqr()<1e-6?new Vec3(1,0,0):flat.normalize();double best=l.getSeaLevel();
        for(int k=0;k<=5;k++)best=Math.max(best,surface(l,(int)Math.floor(pos.x+flat.x*k*120),(int)Math.floor(pos.z+flat.z*k*120)));
        return best;
    }
    static int surface(ServerLevel l,int x,int z){
        var c=l.getChunkSource().getChunkNow(x>>4,z>>4);if(c!=null)return c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
        return l.getChunkSource().getGenerator().getBaseHeight(x,z,net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG,l,l.getChunkSource().randomState());
    }
    public static boolean nearSea(ServerLevel l,double x,double z){
        for(double r:new double[]{600,1200,1800,COAST_REACH})for(int i=0;i<12;i++){double a=i*Math.PI/6;double sx=x+Math.cos(a)*r,sz=z+Math.sin(a)*r;
            if(!com.yourname.radaraddon.strike.StrikeZoneOps.isLand(l,sx,sz)&&!com.yourname.radaraddon.strike.StrikeZoneOps.isLand(l,sx+Math.cos(a)*80,sz+Math.sin(a)*80))return true;}
        return false;
    }
    public static boolean clearStep(ServerLevel l,CampaignUnit u,Vec3 p){
        BlockPos b=BlockPos.containing(p);var c=l.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);
        if(u.kind==CampaignKind.SHIP){
            for(int x=-10;x<=10;x+=5)for(int z=-34;z<=34;z+=4){BlockPos test=new BlockPos(b.getX()+x,l.getSeaLevel()-2,b.getZ()+z);var water=l.getChunkSource().getChunkNow(test.getX()>>4,test.getZ()>>4);if(water==null||!water.getFluidState(test).is(net.minecraft.tags.FluidTags.WATER))return false;}
            return true;
        }
        if(c!=null){double floor=c.getHeight(Heightmap.Types.WORLD_SURFACE,b.getX()&15,b.getZ()&15)+24;if(p.y<=floor){u.vel=new Vec3(u.vel.x*.9,Math.max(8,u.vel.y),u.vel.z*.9);u.pos=u.pos.add(0,.4,0);return false;}return true;}
        // High altitude patrols may use cached generator heights; this is not a weapon collision verdict.
        var sample=com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.lookup(l,b.getX()>>4,b.getZ()>>4);
        if(sample==null){com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService.offer(l,b.getX()>>4,b.getZ()>>4);return false;}
        if(p.y<=sample.maxHeight()+48){u.vel=new Vec3(u.vel.x*.9,Math.max(8,u.vel.y),u.vel.z*.9);u.pos=u.pos.add(0,.4,0);return false;}return true;
    }
    public static boolean spawnShip(ServerLevel l,CampaignSavedData d,CampaignNode n){
        // Bug fix (10-19): only loaded chunks were checked, so ships almost never spawned away from players. Use the generator noise probe instead.
        for(double radius:new double[]{1800,2600,3400})for(int i=0;i<16;i++){double a=i*Math.PI/8;Vec3 p=n.pos.add(Math.cos(a)*radius,0,Math.sin(a)*radius);
            if(com.yourname.radaraddon.strike.StrikeZoneOps.isLand(l,p.x,p.z)||protectedArea(l,p.x,p.z))continue;
            boolean open=true;for(int k=0;k<4&&open;k++){double b=k*Math.PI/2;if(com.yourname.radaraddon.strike.StrikeZoneOps.isLand(l,p.x+Math.cos(b)*60,p.z+Math.sin(b)*60))open=false;}if(!open)continue;
            CampaignRuntime.newUnit(d,n,CampaignKind.SHIP,new Vec3(p.x,l.getSeaLevel(),p.z));return true;}
        n.diagnostic="ship_route_unverified";return false;
    }
}
