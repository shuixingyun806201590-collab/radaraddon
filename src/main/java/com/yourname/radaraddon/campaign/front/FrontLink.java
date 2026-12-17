package com.yourname.radaraddon.campaign.front;

import java.util.List;
import static com.yourname.radaraddon.campaign.front.FrontPlan.pick;

/** Joins successive paths in the same 32-column strip. The connection is
 * reserved at both ages, so opening it never edits a completed piece. */
final class FrontLink {
    private static final int WIDTH=288;
    private static final byte SOIL=1, WALL=2, OPEN=3, BOARD=4;
    private final FrontDepth d;
    private final int gap;
    final int start,end;
    private int bend,elbow;
    private byte[] cells;
    private java.util.List<int[]> route;
    private int min=WIDTH,max;
    private int lastI=-1,lastR;

    FrontLink(FrontDepth d,int gap,int court){
        this.d=d;this.gap=gap;
        int index=Math.floorDiv(d.base,32);
        long h=d.seed+41171L*gap;
        long pair=d.field+Math.floorDiv(index,2)*61381L;
        // Offset the links of the second gap. Occasionally keep both in a
        // pair. A short map edge with only one full strip must still join.
        int mate=(index^1)*32;
        if(mate>=d.edge.lo() && mate+32<=d.edge.hi() && (index&1)!=(pick(pair,2)^gap) && pick(h+15,5)!=0){
            start=-1;end=-1;return;
        }
        int lo=2,hi=29;
        if(gap==0){
            if(court>=16)hi=court-10;
            else lo=court+10;
        }
        int range=hi-lo+1;
        start=lo+pick(h-177,range);
        bend=lo+pick(h+219,range);
        elbow=lo+pick(h-793,range);
        end=lo+pick(h+365,range);
        cells=new byte[32*WIDTH];
        trace();
        // A thin, variable-width walking surface, with a bank only along
        // exposed sides. Neighbours are taken in world X/Z, not skew indices.
        int a=min,b=max;
        for(int i=1;i<31;i++)for(int r=a;r<=b;r++)if(get(i,r)==BOARD){
            if(pick(h+r/6,4)!=0)mark(i+1,adjacent(i,i+1,r),OPEN);
        }
        for(int i=0;i<32;i++)for(int r=min;r<=max;r++)if(get(i,r)>=OPEN){
            mark(i,r+1,WALL);mark(i,r-1,WALL);
            if(i>0)mark(i-1,adjacent(i,i-1,r),WALL);
            if(i<31)mark(i+1,adjacent(i,i+1,r),WALL);
        }
        for(int i=0;i<32;i++)for(int r=min;r<=max;r++)if(get(i,r)==WALL){
            long seed=h+i*571L+r*91L;
            if(i>0 && pick(seed,5)<3)mark(i-1,adjacent(i,i-1,r),SOIL);
            if(i<31 && pick(seed+19,5)<3)mark(i+1,adjacent(i,i+1,r),SOIL);
        }
    }

    private static int lerp(int a,int b,int t,int n){return a+Math.round((b-a)*t/(float)n);}
    private int adjacent(int a,int b,int r){
        return r+d.side*(d.edge.at(d.base+a)-d.edge.at(d.base+b));
    }

    private void step(int i,int t,int n){
        int r=lerp(d.low(gap,i),d.high(gap,i),t,n);
        if(lastI>=0){
            int j=adjacent(lastI,i,lastR);
            for(;j!=r;j+=Integer.signum(r-j))mark(i,j,BOARD);
        }
        mark(i,r,BOARD);
        lastI=i;lastR=r;
    }

    private void trace(){
        int n=80;
        for(int t=0;t<=n;t++){
            int i=t<=14?start:t<=32?lerp(start,bend,t-14,18):t<=52?lerp(bend,elbow,t-32,20)
                    :t<67?lerp(elbow,end,t-52,15):end;
            while(lastI>=0 && Math.abs(i-lastI)>1)step(lastI+Integer.signum(i-lastI),t,n);
            step(i,t,n);
        }
    }

    // Trace only on demand for a reinforcement. Normal terrain planning allocates no waypoints.
    java.util.List<int[]> path(){
        if(start<0)return List.of();
        if(route==null){
            route=new java.util.ArrayList<>();
            lastI=-1;
            trace();
        }
        return route;
    }

    private void mark(int i,int r,byte kind){
        if(r<d.low(gap,i) || r>d.high(gap,i))return;
        if(route!=null && kind==BOARD){
            int k=d.base+i, m=d.edge.at(k)+d.side*r;
            if(route.isEmpty() || route.get(route.size()-1)[0]!=k || route.get(route.size()-1)[1]!=m)
                route.add(new int[]{k,m});
            return;
        }
        int j=i*WIDTH+r;
        if(cells[j]<kind)cells[j]=kind;
        min=Math.min(min,r);max=Math.max(max,r);
    }

    byte get(int i,int r){return cells==null || r<min || r>max?0:cells[i*WIDTH+r];}

    void emit(List<List<FrontBlock>> sections){
        if(cells==null)return;
        for(int i=0;i<32;i++)for(int r=min;r<=max;r++){
            byte c=get(i,r);
            if(c==0)continue;
            int part=(r-min)*8/(max-min+1);
            if(c==SOIL)d.earth(sections.get(part),i,r,d.seed+741L*i+31L*r);
            else d.dig(sections.get(part),i,r,c==WALL,c==BOARD,3);
        }
    }
}
