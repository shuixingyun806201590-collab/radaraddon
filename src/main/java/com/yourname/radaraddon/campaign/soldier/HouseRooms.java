package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import java.util.function.BiPredicate;

/** Flood from the planned entrance on the actual loaded ground floor. */
public final class HouseRooms {
    private HouseRooms(){}
    private static final int[] STEP={0,1,0,-1,0};
    public static List<int[]> find(SoldierGround world,int x,int y,int z,BiPredicate<Integer,Integer> inside){
        List<int[]> rooms=new ArrayList<>();
        if(!world.standable(x,y,z)){
            if(world.standable(x,y+1,z))y++;
            else if(world.standable(x,y-1,z))y--;
            else return rooms;
        }
        ArrayDeque<int[]> open=new ArrayDeque<>();
        Set<Long> seen=new HashSet<>();
        open.add(new int[]{x,y,z});
        seen.add(key(x,z));
        while(!open.isEmpty() && rooms.size()<64 && seen.size()<256){
            int[] p=open.remove();
            for(int i=0;i<4;i++){
                int a=p[0]+STEP[i],b=p[2]+STEP[i+1];
                if(!seen.add(key(a,b)) || !inside.test(a,b) || !world.loaded(a,b))continue;
                int floor=p[1];
                if(!world.standable(a,floor,b)){
                    if(floor<=y && world.standable(a,floor+1,b))floor++;
                    else if(floor>=y && world.standable(a,floor-1,b))floor--;
                    else continue;
                }
                if(world.open(a,floor,b))continue;
                int[] cell={a,floor,b};
                open.add(cell);rooms.add(cell);
            }
        }
        // Keep the door clear for the last member.
        Collections.reverse(rooms);
        return rooms;
    }
    private static long key(int x,int z){return ((long)x<<32) ^ (z&0xffffffffL);}
}
