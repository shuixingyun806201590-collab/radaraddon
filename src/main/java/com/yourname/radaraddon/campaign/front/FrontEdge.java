package com.yourname.radaraddon.campaign.front;

import java.util.ArrayList;
import java.util.List;

/** A shared world-map boundary. The major coordinate always increases, regardless of polygon winding. */
public record FrontEdge(int held, int other, int ax, int az, int bx, int bz, int home, long seed, boolean close, int city) {
    public FrontEdge(int held,int other,int ax,int az,int bx,int bz,int home,long seed,boolean close){
        this(held,other,ax,az,bx,bz,home,seed,close,-1);
    }
    public FrontEdge(int held,int other,int ax,int az,int bx,int bz,int home,long seed){
        this(held,other,ax,az,bx,bz,home,seed,false);
    }
    public FrontEdge compactLine(){return new FrontEdge(held,other,ax,az,bx,bz,home,seed,true,city);}
    public static List<FrontEdge> between(int held, int other, int[] a, int[] b, int cx, int cz, long seed) {
        List<FrontEdge> edges = new ArrayList<>();
        for (int i=0; i<a.length; i+=2) {
            int end=(i+2)%a.length;
            for (int j=0; j<b.length; j+=2) {
                int prev=(j+2)%b.length;
                if (a[i]!=b[prev] || a[i+1]!=b[prev+1] || a[end]!=b[j] || a[end+1]!=b[j+1]) continue;
                int x=a[i], z=a[i+1], u=a[end], v=a[end+1];
                boolean alongX=Math.abs(u-x)>=Math.abs(v-z);
                if (Math.max(Math.abs(u-x),Math.abs(v-z)) < 32) continue;
                if (alongX ? x>u : z>v) { int t=x; x=u; u=t; t=z; z=v; v=t; }
                long cross=(long)(u-x)*(cz-z)-(long)(v-z)*(cx-x);
                if (cross!=0) edges.add(new FrontEdge(held,other,x,z,u,v,(alongX?cross:-cross)>0?1:-1,seed));
                break;
            }
        }
        return edges;
    }

    // Normal edges always have two nonnegative town slots.
    public boolean drill(){return held==-1 && other==-2;}
    public boolean alongX() {return Math.abs(bx-ax)>=Math.abs(bz-az);}
    public int major(int x,int z) {return alongX()?x:z;}
    public int minor(int x,int z) {return alongX()?z:x;}
    public int lo() {return major(ax,az);}
    public int hi() {return major(bx,bz);}
    public int at(int k) {
        return (int)Math.round(minor(ax,az)+(double)(k-lo())*(minor(bx,bz)-minor(ax,az))/(hi()-lo()));
    }
    public int x(int k,int m) {return alongX()?k:m;}
    public int z(int k,int m) {return alongX()?m:k;}
    public int town(int side) {return side==home?held:other;}
    public static long mix(long x) {
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
    public long key(int strip,int side,int part) {
        return mix(seed ^ mix(((long)strip<<16) ^ (part*4L+(side>0?1:0)+(alongX()?2:0))));
    }
}
