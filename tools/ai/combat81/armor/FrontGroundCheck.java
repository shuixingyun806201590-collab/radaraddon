package com.yourname.radaraddon.ai.ground;

/** Narrow rut geometry only. Block type, fluids and load state are probed in the level. */
public final class FrontGroundCheck {
    public static void main(String[] args) {
        int checks=0;
        for(int low:new int[]{-54,73,75,180}){
            for(int rise=0;rise<=8;rise++)for(int left=-3;left<=2;left++)for(int right=-3;right<=2;right++){
                int lip=low+rise;
                boolean safe=rise>=1 && rise<=4 && (left==0 || left==-1) && (right==0 || right==-1);
                if(GroundTerrainLevel.shoulders(low,lip,lip+left,lip+right)!=safe)
                    throw new AssertionError("span "+low+" "+lip+" "+left+" "+right);
                checks++;
            }
            if(GroundTerrainLevel.shoulders(low,low+2,Integer.MIN_VALUE,low+2)
                    || GroundTerrainLevel.shoulders(low,low+2,low+2,Integer.MIN_VALUE))
                throw new AssertionError("unloaded shoulder");
            checks+=2;
        }
        System.out.println("PASS front track supports "+checks);
    }
}
