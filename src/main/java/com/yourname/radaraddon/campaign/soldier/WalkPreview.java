package com.yourname.radaraddon.campaign.soldier;

import java.util.*;

/** Bounded, read-only walk estimate. No entity navigation is changed by moving the cursor. */
public final class WalkPreview {
    private WalkPreview(){}
    private static final int[] DX={1,0,-1,0},DZ={0,1,0,-1};
    public static int[] find(SoldierGround g,int x,int y,int z,int gx,int gz,int budget){
        if(Math.hypot((double)x-gx,(double)z-gz)>96 || !g.loaded(x,z))return new int[0];
        // x, y, z, cost, estimate, parent index
        List<int[]> closed=new ArrayList<>();
        PriorityQueue<int[]> open=new PriorityQueue<>(Comparator.<int[]>comparingInt(a->a[4]).thenComparingInt(a->-a[3]));
        Set<Long> seen=new HashSet<>();
        open.add(new int[]{x,y,z,0,0,-1});
        while(!open.isEmpty() && closed.size()<budget){
            int[] at=open.poll();
            long key=((long)(at[0]-x)&0xffffL)<<32 | ((long)(at[2]-z)&0xffffL)<<16 | (at[1]&0xffffL);
            if(!seen.add(key))continue;
            if(at[0]==gx && at[2]==gz){
                int[] out=new int[2*(at[3]+1)];
                while(true){
                    out[at[3]*2]=at[0];out[at[3]*2+1]=at[2];
                    if(at[5]<0)return out;
                    at=closed.get(at[5]);
                }
            }
            int parent=closed.size();closed.add(at);
            for(int i=0;i<4;i++){
                int a=at[0]+DX[i],b=at[2]+DZ[i],h=at[1];
                if(!g.loaded(a,b))continue;
                if(!g.standable(a,h,b)){
                    if(g.standable(a,h+1,b) && !g.solid(at[0],h+2,at[2]))h++;
                    else if(g.standable(a,h-1,b) && !g.solid(a,h+1,b))h--;
                    else continue;
                }
                int cost=at[3]+1;
                open.add(new int[]{a,h,b,cost,cost+Math.abs(gx-a)+Math.abs(gz-b),parent});
            }
        }
        return new int[0];
    }
}
