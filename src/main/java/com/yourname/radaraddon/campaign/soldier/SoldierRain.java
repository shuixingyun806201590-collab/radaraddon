package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** Client only. Keep the two roof tests separate and stagger expiry across a formation. */
public final class SoldierRain {
    private final long[] cell=new long[2], until=new long[2];
    private final int[] answer=new int[2];
    private SoldierRain(){}

    public static int sample(Entity entity,Level level,BlockPos pos){
        if(!(entity instanceof SoldierMob mob))return -1;
        SoldierRain cache=mob.rainCache;
        if(cache==null)mob.rainCache=cache=new SoldierRain();
        long tick=level.getGameTime();
        int i=pos.getY()>entity.getBlockY()?1:0;
        long key=pos.asLong();
        if(tick>=cache.until[i] || key!=cache.cell[i] || tick<cache.until[i]-20){
            cache.answer[i]=level.isRainingAt(pos)?1:0;
            cache.cell[i]=key;
            cache.until[i]=tick+20-Math.floorMod(tick+mob.getId(),20);
        }
        return cache.answer[i];
    }
}
