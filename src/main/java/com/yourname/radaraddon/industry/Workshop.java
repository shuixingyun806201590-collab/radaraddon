package com.yourname.radaraddon.industry;

public final class Workshop {
    public final int type;
    public final long core;
    public final int[] recipe=new int[3],mode=new int[3],amount=new int[3];
    public Workshop(int type,long core) { this.type=type; this.core=core; }
    public int output(int i) { return (type==0?4:8)+recipe[i]; }
    public static int[] cost(int out) {
        int[] c=new int[8];
        if(out<8) c[out-4]=1;
        else if(out==8) { c[5]=2; c[6]=2; c[7]=1; }
        else { c[4]=4; c[5]=2; c[7]=2; }
        return c;
    }
}
