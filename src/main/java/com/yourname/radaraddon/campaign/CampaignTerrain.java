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
        for(int i=0;i<16;i++){double a=i*Math.PI/8;Vec3 p=n.pos.add(Math.cos(a)*1800,0,Math.sin(a)*1800);BlockPos b=BlockPos.containing(p.x,l.getSeaLevel()-1,p.z);
            var c=l.getChunkSource().getChunkNow(b.getX()>>4,b.getZ()>>4);if(c==null||c.getFluidState(b).isEmpty())continue;
            CampaignRuntime.newUnit(d,n,CampaignKind.SHIP,new Vec3(p.x,l.getSeaLevel(),p.z));return true;}
        n.diagnostic="ship_route_unverified";return false;
    }
}
