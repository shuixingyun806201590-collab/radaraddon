package com.yourname.radaraddon.campaign;

import java.util.LinkedHashSet;

public final class SurveyStrip {
    private SurveyStrip(){}
    public static LinkedHashSet<Long> cells(int ax,int az,int bx,int bz){
        double dx=(double)bx-ax,dz=(double)bz-az,length=Math.hypot(dx,dz);
        if(length>1536 || Math.abs((long)ax)>30000000 || Math.abs((long)az)>30000000)throw new IllegalArgumentException();
        int steps=Math.max(1,(int)Math.ceil(length/8));
        int sideX=Math.abs(dx)<Math.abs(dz)?1:0,sideZ=1-sideX;
        LinkedHashSet<Long> cells=new LinkedHashSet<>();
        for(int i=0;i<=steps;i++){
            int x=(int)Math.floor((ax+dx*i/steps)/16),z=(int)Math.floor((az+dz*i/steps)/16);
            for(int j=-1;j<=1;j++)cells.add(((x+j*sideX)&0xffffffffL)|((long)(z+j*sideZ)<<32));
        }
        return cells;
    }
}
