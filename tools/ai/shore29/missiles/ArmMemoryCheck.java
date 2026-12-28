package com.yourname.radaraddon.guidance;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public final class ArmMemoryCheck {
    private static void require(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        require(EmitterWatch.MEMORY_TICKS==100 && EmitterWatch.MODERN_MEMORY_TICKS==400);
        require(ArmSeeker.COMMIT_RANGE==25 && ArmSeeker.MODERN_COMMIT_RANGE==72);
        var data=new CompoundTag();
        for(int t=1;t<=401;t++){
            require(EmitterWatch.advanceMemory(data,1000+t)==t);
            require(EmitterWatch.advanceMemory(data,1000+t)==t);
            if(t==141)data=data.copy();
        }
        data.putInt("radaraddon_arm_memory",0);
        require(EmitterWatch.advanceMemory(data,1411)==10);
        for(int range=0;range<=10000;range++)require(ArmSeeker.modernError(range)*Math.sqrt(8)<6);
        for(int clearance:new int[]{10,199,200,450})for(int range:new int[]{350,400,401,800,2600}){
            var tag=new CompoundTag();
            var target=new Vec3(range,0,0);
            Vec3 first=ArmLoft.aim(tag,Vec3.ZERO,target,range,clearance,3);
            boolean climb=clearance<200&&range>400;
            require((first.y>0)==climb);
            require(ArmLoft.aim(tag,Vec3.ZERO,target,250,10,3).equals(target));
            require(ArmLoft.aim(tag.copy(),Vec3.ZERO,target,1600,20,3).equals(target));
        }
        System.out.println("PASS arm memory, save, duplicate ticks, commit, 10001 error bounds, 20 phase edges");
    }
}
