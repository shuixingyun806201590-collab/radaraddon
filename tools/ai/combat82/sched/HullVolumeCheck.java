package com.yourname.radaraddon.campaign;

import java.util.Random;
import net.minecraft.server.level.ServerLevel;

/** Oracle for inclusive bounds, missing columns, local indices, negative coordinates and water. */
public final class HullVolumeCheck {
    public static void main(String[] args) {
        ServerLevel world = new ServerLevel();
        Random rng = new Random(82);
        for(int i=0;i<5000;i++) {
            int x0 = rng.nextInt(2048)-1024, z0 = rng.nextInt(2048)-1024, y0 = rng.nextInt(480)-111;
            int x1 = x0+rng.nextInt(39), z1=z0+rng.nextInt(39), y1=y0+rng.nextInt(20);
            boolean fluid=i%2==0, first=i%3==0;
            int expected=0;
            for(int x=x0;x<=x1;x++) for(int y=y0;y<=y1;y++) for(int z=z0;z<=z1;z++) {
                int v=ServerLevel.value(x,y,z);
                if(v==1||v==2&&!fluid) expected++;
            }
            int got=CampaignHullVolume.scan(world,x0,y0,z0,x1,y1,z1,first,fluid);
            if(got!=(first&&expected>0?1:expected)) throw new AssertionError("box "+i+" expected "+expected+" got "+got);
        }
        world.missing=true;
        if(CampaignHullVolume.scan(world,0,80,0,1,82,1,true,true)!=-1)throw new AssertionError("unready");
        world.missing=false;
        world.reads=0;
        // Fighter envelope 21 x 13 x 25, completely empty air.
        if(CampaignHullVolume.scan(world,-10,170,-12,10,182,12,true,false)!=0||world.reads!=4)throw new AssertionError();
        System.out.println("PASS 5000 volumes + unready + fighter chunk reads 6825 -> "+world.reads);
    }
}
