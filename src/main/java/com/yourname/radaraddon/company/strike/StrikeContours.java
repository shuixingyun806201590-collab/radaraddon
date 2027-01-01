package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.dhground.DhGroundServer;
import net.minecraft.server.level.ServerLevel;

/** Coarse survey from immutable town heights or the last terrain samples, with the actual target outline. */
final class StrikeContours {
    private StrikeContours() {}

    static byte[] render(ServerLevel level, StrikePhotoJob j) {
        StrikePhotoInput in=j.input;
        int size=in.size;
        byte[] tones=new byte[size*size];
        int[] above=new int[size];
        for (int v=0;v<size;v++) {
            int left=0, tile=0;
            for (int u=0;u<size;u++) {
                int i=v*size+u,x=u+in.x0,z=v+in.z0;
                if ((u&7)==0 && j.heights==null)
                    tile=level==null ? Integer.MIN_VALUE : DhGroundServer.cachedSurface(level,x,z);
                int y=in.observed[i]!=0 ? in.observedY[i] : j.heights!=null ? j.heights.ground(x,z)
                        : tile==Integer.MIN_VALUE ? j.fallbackGround : tile;
                int band=Math.floorDiv(y,3);
                int light=u>0 && left!=band || v>0 && above[u]!=band ? 1 : 5+Math.floorMod(band,4);
                if (u%16==0 || v%16==0) light=Math.max(1,light-2);
                if (in.target.contains(x,z) && (!in.target.contains(x+1,z)||!in.target.contains(x-1,z)
                        || !in.target.contains(x,z+1)||!in.target.contains(x,z-1))) light=15;
                tones[i]=(byte)light;
                left=above[u]=band;
            }
        }
        return StrikePhotoCodec.encode(tones,size);
    }
}
