package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.munition.terrain.AmmoBaseHeightService;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** One frame's cover estimates. Missing columns never trigger synchronous generation. */
final class RemoteSight {
    private final ServerLevel level;
    private final Map<Long,Integer> heights=new HashMap<>();
    private int budget=16;
    RemoteSight(ServerLevel level){this.level=level;}
    private int column(int x,int z){
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk!=null)return 1+chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
        long k=ChunkPos.asLong(x>>4,z>>4);
        Integer cached=heights.get(k);if(cached!=null)return cached;
        var tile=AmmoBaseHeightService.lookup(level,x>>4,z>>4);
        if(tile==null && budget>0){budget--;AmmoBaseHeightService.offer(level,x>>4,z>>4);}
        int height=tile==null?Integer.MIN_VALUE:tile.maxHeight()-4;
        heights.put(k,height);return height;
    }
    boolean blocked(RemoteBattle a,RemoteBattle b){
        Vec3 from=new Vec3(a.x,a.y+1.5,a.z),to=new Vec3(b.x,b.y+1.5,b.z);
        if(SquadSmoke.blocked(level,from,to))return true;
        int n=(int)Math.ceil(Math.hypot(a.x-b.x,a.z-b.z)/12);
        for(int i=1;i<n;i++){
            Vec3 p=from.lerp(to,(double)i/n);
            if(column((int)Math.floor(p.x),(int)Math.floor(p.z))>p.y+1)return true;
        }
        return false;
    }
    double surface(Vec3 point){
        int y=column((int)Math.floor(point.x),(int)Math.floor(point.z));
        return y==Integer.MIN_VALUE?point.y:y;
    }
}
