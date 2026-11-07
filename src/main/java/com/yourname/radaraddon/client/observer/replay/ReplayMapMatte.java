package com.yourname.radaraddon.client.observer.replay;

import java.io.InterruptedIOException;

/** Presentation colours for unsurveyed background only. Never supplies terrain samples. */
public final class ReplayMapMatte {
    static final int FOG=0xff80919d;
    static final int GRID=128, SIDE=GRID+1;
    private static final int RADIUS=4;
    private final int stride;
    private final int[] nodes;

    private ReplayMapMatte(int stride,int[] nodes){this.stride=stride;this.nodes=nodes;}

    static ReplayMapMatte build(int[] raw,int side,int known) throws InterruptedIOException {
        if(known==0||known==raw.length)return null;
        int stride=(side-1)/GRID;
        int[] count=new int[SIDE*SIDE],red=new int[count.length],green=new int[count.length],blue=new int[count.length];
        for(int z=0;z<side;z++){
            if((z&31)==0&&Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            int row=Math.min(GRID,(z+stride/2)/stride)*SIDE;
            for(int x=0;x<side;x++){
                int c=raw[z*side+x];if((c>>>24)==0)continue;
                int n=row+Math.min(GRID,(x+stride/2)/stride);
                count[n]++;red[n]+=(c>>16)&255;green[n]+=(c>>8)&255;blue[n]+=c&255;
            }
        }
        int[] nodes=new int[count.length];
        for(int i=0;i<count.length;i++)if(count[i]>0){
            red[i]/=count[i];green[i]/=count[i];blue[i]/=count[i];
        }
        // A fixed stencil on the coarse guide, not on each of the four million displayed texels.
        for(int z=0;z<SIDE;z++){
            if((z&15)==0&&Thread.currentThread().isInterrupted())throw new InterruptedIOException("地图读取已取消");
            for(int x=0;x<SIDE;x++){
                int nearest=RADIUS*RADIUS,r=0,g=0,b=0,total=0;
                for(int nz=Math.max(0,z-RADIUS+1);nz<=Math.min(GRID,z+RADIUS-1);nz++){
                    for(int nx=Math.max(0,x-RADIUS+1);nx<=Math.min(GRID,x+RADIUS-1);nx++){
                        int n=nz*SIDE+nx;
                        if(count[n]==0)continue;
                        int dx=nx-x,dz=nz-z,d2=dx*dx+dz*dz,weight=RADIUS*RADIUS-d2;
                        if(weight<=0)continue;
                        nearest=Math.min(nearest,d2);
                        weight*=weight;total+=weight;
                        r+=red[n]*weight;g+=green[n]*weight;b+=blue[n]*weight;
                    }
                }
                int c=FOG;
                if(total>0){
                    double t=1-Math.sqrt(nearest)/RADIUS;
                    // Keep a small fog veil even at the boundary of measured terrain.
                    double amount=.87*t*t*(3-2*t);
                    c=mix(FOG,0xff000000|((r/total)<<16)|((g/total)<<8)|(b/total),amount);
                }
                nodes[z*SIDE+x]=c;
            }
        }
        return new ReplayMapMatte(stride,nodes);
    }

    int color(int x,int z){
        int cx=Math.min(GRID-1,x/stride),cz=Math.min(GRID-1,z/stride),n=cz*SIDE+cx;
        double fx=(x-cx*stride)/(double)stride,fz=(z-cz*stride)/(double)stride;
        return mix(mix(nodes[n],nodes[n+1],fx),mix(nodes[n+SIDE],nodes[n+SIDE+1],fx),fz);
    }
    private static int mix(int a,int b,double t){
        return 0xff000000|(channel(a>>16,b>>16,t)<<16)|(channel(a>>8,b>>8,t)<<8)|channel(a,b,t);
    }
    private static int channel(int a,int b,double t){return (int)((a&255)*(1-t)+(b&255)*t+.5);}
}
