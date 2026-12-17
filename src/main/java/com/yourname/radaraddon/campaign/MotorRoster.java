package com.yourname.radaraddon.campaign;

/** Each slot keeps its campaign contact across virtual/physical transfers, plus its own replacement deadline. */
final class MotorRoster {
    static final long DELAY=20L*60*3;
    private MotorRoster(){}
    static long[] reconcile(long[] old,long now,long first,long second){
        // [id A, id B, ready A, ready B]; B starts counting only after the opening unit joins.
        long[] v=old.length==4?old.clone():new long[]{0,0,now,Long.MAX_VALUE};
        for(int i=2;i<4;i++)if(v[i]!=Long.MAX_VALUE)v[i]=Math.min(v[i],now+DELAY);
        for(int i=0;i<2;i++)if(v[i]!=0 && v[i]!=first && v[i]!=second){
            v[i]=0; v[i+2]=now+DELAY;
        }
        for(long id:new long[]{first,second}){
            if(id==0||id==v[0]||id==v[1])continue;
            int slot=v[0]!=0?1:v[1]!=0?0:v[2]<=v[3]?0:1;
            v[slot]=id;
            if(v[3]==Long.MAX_VALUE)v[3]=now+DELAY;
        }
        return v;
    }
    static long waitTicks(long[] v,long now){
        if(v.length!=4)return 0;
        long due=Math.min(v[0]==0?v[2]:Long.MAX_VALUE,v[1]==0?v[3]:Long.MAX_VALUE);
        return due==Long.MAX_VALUE?Long.MAX_VALUE:Math.max(0,due-now);
    }
}
