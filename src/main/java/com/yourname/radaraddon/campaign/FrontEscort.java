package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.munition.terrain.LeasePurpose;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** A side shares windows around occupied and prospective cells. One new
 * window per five ticks. No scan over a missing chunk, no whole-route lease. */
final class FrontEscort {
    private final UUID owner = UUID.randomUUID();
    private final long[] cells=new long[16],renewed=new long[16];
    private int count;
    private long next;

    boolean request(ServerLevel l,int x,int z,long now){
        int cx=Math.floorDiv(x,48)*3+1,cz=Math.floorDiv(z,48)*3+1;
        long key=ChunkPos.asLong(cx,cz);
        int i=0;
        while(i<count){
            if(now-renewed[i]>=AmmoChunkLeases.OWNER_TTL){
                cells[i]=cells[--count];renewed[i]=renewed[count];continue;
            }
            if(cells[i]==key){
                if(now-renewed[i]<10)return true;
                break;
            }
            i++;
        }
        if(i==count && (now<next || count>=cells.length))return false;
        if(!AmmoChunkLeases.request(l,owner,new ChunkPos(cx,cz),LeasePurpose.OBSERVATION,3))return false;
        if(i==count){count++;next=now+5;}
        cells[i]=key;renewed[i]=now;
        return true;
    }
    void close(ServerLevel l){
        AmmoChunkLeases.release(l,owner);
        count=0;
    }
}
