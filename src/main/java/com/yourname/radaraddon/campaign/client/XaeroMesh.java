package com.yourname.radaraddon.campaign.client;

import java.util.Arrays;

/** Row-indexed runs of marching-square templates. Panning changes only the projected visible range. */
final class XaeroMesh {
    private final XaeroLand land;
    private final int[] rows;
    private long[] runs,joints;
    private int count;

    XaeroMesh(XaeroLand land,byte[] cells) {
        this.land=land;
        rows=new int[land.h+2];
        runs=new long[Math.max(32,3*land.h)];
        joints=new long[runs.length];
        for (int j=0;j<=land.h;j++) {
            rows[j]=count;
            int a=0,d=0;
            for (int i=0;i<=land.w;i++) {
                int b=j==0 || i==land.w ? 0 : cells[(j-1)*land.w+i];
                int c=j==land.h || i==land.w ? 0 : cells[j*land.w+i];
                int tile=a | b<<2 | c<<4 | d<<6;
                if (tile!=0) {
                    int start=i;
                    if (a==b && d==c && !XaeroTile.TILES[tile].hasFront()) {
                        while (i+1<land.w && (j==0 || cells[(j-1)*land.w+i+1]==b)
                                && (j==land.h || cells[j*land.w+i+1]==c)) i++;
                    }
                    if (count==runs.length) {
                        runs=Arrays.copyOf(runs,2*count);
                        joints=Arrays.copyOf(joints,2*count);
                    }
                    if (XaeroTile.TILES[tile].hasFront()) {
                        // Identical samples from both cells sharing an edge, in increasing x/z order.
                        long top=a+b==3 ? joint(cells,(j-1)*land.w+i-1,1,land.w,j-1,land.h) : 0;
                        long right=b+c==3 ? joint(cells,(j-1)*land.w+i,land.w,1,i,land.w) : 0;
                        long bottom=d+c==3 ? joint(cells,j*land.w+i-1,1,land.w,j,land.h) : 0;
                        long left=a+d==3 ? joint(cells,(j-1)*land.w+i-1,land.w,1,i-1,land.w) : 0;
                        joints[count]=top | right<<16 | bottom<<32 | left<<48;
                    }
                    runs[count++]=((long)start<<32) | ((long)(i+1)<<8) | tile;
                }
                a=b;
                d=c;
            }
        }
        rows[land.h+1]=count;
        runs=Arrays.copyOf(runs,count);
        joints=Arrays.copyOf(joints,count);
    }

    // Smooth the crossing along its edge with a five-sample filter. Clamp it inside
    // the original cell, and retain the slope for joining the two sides of the ribbon.
    private static long joint(byte[] cells,int a,int across,int along,int pos,int length) {
        int offset=0,slope=0;
        for (int k=-2;k<=2;k++) {
            if (k==0 || pos+k<0 || pos+k>=length) continue;
            int p=a+k*along;
            if (cells[p]==0 || cells[p]!=cells[p+across]) continue;
            int shift=cells[p]==cells[a] ? 1 : -1;
            offset+=shift*(Math.abs(k)==1 ? 38 : 15);
            slope+=shift*Integer.signum(k)*(Math.abs(k)==1 ? 42 : 16);
        }
        return (Math.max(-53,Math.min(53,offset))&255) | ((slope&255)<<8);
    }

    int runs() { return count; }

    void draw(ThreatCanvas canvas,XaeroViewport v,boolean front) {
        double size=v.pixels(land.step),x=v.x(land.x)-size*.5,y=v.y(land.z)-size*.5;
        if (!(size>0) || !Double.isFinite(size+x+y)) return;
        int first=Math.max(0,(int)Math.floor((-y-5)/size));
        int end=Math.min(land.h+1,(int)Math.ceil((v.h()+5-y)/size));
        double left=(-5-x)/size,right=(v.w()+5-x)/size;
        if (left>=land.w+1 || right<=0) return;
        for (int j=first;j<end;j++) {
            int low=rows[j],high=rows[j+1];
            while (low<high) {
                int mid=(low+high)>>>1;
                if (((runs[mid]>>>8)&0xffffff)<=left) low=mid+1; else high=mid;
            }
            for (int k=low;k<rows[j+1];k++) {
                long run=runs[k];
                int start=(int)(run>>>32);
                if (start>=right) break;
                var tile=XaeroTile.TILES[(int)run&255];
                if (front && !tile.hasFront()) continue;
                double px=x+start*size,py=y+j*size,w=(((run>>>8)&0xffffff)-start)*size;
                if (front) tile.front(canvas,px,py,w,size,joints[k]);
                else tile.fill(canvas,px,py,w,size,joints[k]);
            }
        }
    }
}
