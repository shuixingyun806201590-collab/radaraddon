package com.yourname.radaraddon.ai.ground.body;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
public final class S50EnvelopeCheck {
    public static void main(String[] args){
        int checks=0;
        for(Direction d:new Direction[]{Direction.WEST,Direction.SOUTH,Direction.NORTH,Direction.EAST}){
            for(int i=19;i<48;i++){
                int x=-i*d.getStepX(),z=-i*d.getStepZ();
                AABB b=new AABB(x+.2,13,z+.2,x+.8,14,z+.8);
                if(GroundS50Site.overlap(b,0,0,0,d)!=(i<=42))throw new AssertionError("tail "+d+" "+i);
                if(GroundS50Site.overlap(b,0,12,0,d))throw new AssertionError("lift "+d+" "+i);
                checks+=2;
            }
        }
        for(int i=1;i<=9;i++)if(GroundS50Site.reason(-i).equals("OK"))throw new AssertionError(i);
        System.out.println("S50EnvelopeCheck passed "+(checks+9));
    }
}
