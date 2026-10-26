package com.yourname.radaraddon.gps;

/** Four-cell LOD reduction without allocations; unknown heights remain unknown. */
public final class GpsTerrainReducer {
    private GpsTerrainReducer() {}
    public static long reduce(int[] colors,short[] heights,byte[] quality,int a,int b,int c,int d) {
        int n=0,r=0,g=0,bl=0,ys=0,yn=0,q=0;
        for(int k=0;k<4;k++) {
            int i=k==0?a:k==1?b:k==2?c:d,co=colors[i],qu=quality[i]&255;
            if(qu==0||(co&0xffffff)==0x05080c||(co>>>24)==0)continue;
            // A coarse cell's provenance must describe every value used in its average.
            // Predictions must not lower observed terrain while being relabelled observed.
            if(qu<q)continue;
            if(qu>q){n=r=g=bl=ys=yn=0;q=qu;}
            n++;r+=(co>>>16)&255;g+=(co>>>8)&255;bl+=co&255;
            if(heights[i]!=Short.MIN_VALUE){ys+=heights[i];yn++;}
        }
        if(n==0)return ((long)(Short.MIN_VALUE&65535))<<32;
        int color=0xff000000|(r/n)<<16|(g/n)<<8|bl/n;
        int y=yn==n?Math.round((float)ys/yn):Short.MIN_VALUE;
        return (color&0xffffffffL)|((long)(y&65535)<<32)|((long)q<<48);
    }
    public static int color(long value){return (int)value;}
    public static short height(long value){return (short)(value>>>32);}
    public static int quality(long value){return (int)(value>>>48)&255;}
}
