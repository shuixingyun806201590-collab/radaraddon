package com.yourname.radaraddon.campaign;

import java.util.LinkedHashSet;

public final class SurveyStrip {
    public static final int WIDTH=9, RANGE=65536;
    private static final int TAKEOFF_COST=96, COST_PER_100M=56;
    private SurveyStrip(){}

    public static int price(double meters){
        if(!Double.isFinite(meters) || meters<0 || meters>2.0*RANGE)throw new IllegalArgumentException();
        return TAKEOFF_COST+COST_PER_100M*(int)Math.ceil(meters/100.0);
    }
    public static boolean inRange(double px,double pz,int x,int z){
        return Math.hypot(px-x,pz-z)<=RANGE;
    }
    private static boolean world(int n){return Math.abs((long)n)<30_000_000;}

    public static LinkedHashSet<Long> cells(int ax,int az,int bx,int bz){
        double dx=(double)bx-ax,dz=(double)bz-az,length=Math.hypot(dx,dz);
        // Both endpoints must be within RANGE of the observer. Bound allocation even for forged coordinates.
        if(length>2.0*RANGE || !world(ax) || !world(az) || !world(bx) || !world(bz))throw new IllegalArgumentException();
        int steps=Math.max(1,(int)Math.ceil(length/8));
        int sideX=Math.abs(dx)<Math.abs(dz)?1:0,sideZ=1-sideX;
        LinkedHashSet<Long> cells=new LinkedHashSet<>();
        for(int i=0;i<=steps;i++){
            int x=(int)Math.floor((ax+dx*i/steps)/16),z=(int)Math.floor((az+dz*i/steps)/16);
            for(int j=-4;j<=4;j++){
                int cx=x+j*sideX,cz=z+j*sideZ;
                if(!world(cx*16) || !world(cx*16+15) || !world(cz*16) || !world(cz*16+15))throw new IllegalArgumentException();
                cells.add((cx&0xffffffffL)|((long)cz<<32));
            }
        }
        return cells;
    }
}
