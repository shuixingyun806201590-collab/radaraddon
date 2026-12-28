package com.yourname.radaraddon.campaign;

/** Work only on the already sampled city raster. No world/chunk access. */
public final class LandingRules {
    private LandingRules() {}
    public static final int PARTY = 15, BUFFER = 96;
    public static final int CARRIER_RANGE = 300, WAVE_TICKS = 700;

    public static boolean inRange(double x,double z,int cx,int cz,int radius,int shoreX,int shoreZ){
        if(radius<0 || !Double.isFinite(x) || !Double.isFinite(z))return false;
        double edge=(double)radius+CARRIER_RANGE, dx=x-cx, dz=z-cz;
        if(dx*dx+dz*dz<=edge*edge)return true;
        dx=x-shoreX; dz=z-shoreZ;
        return dx*dx+dz*dz<=CARRIER_RANGE*CARRIER_RANGE;
    }
    public static int shore(byte[] map, int n) {
        if(n<3 || map.length!=n*n)return -1;
        int best=-1, score=Integer.MIN_VALUE;
        for(int z=1;z<n-1;z++)for(int x=1;x<n-1;x++){
            int i=z*n+x, v=map[i];
            if(v!=0 && v!=3 && v!=5)continue;
            int water=0,land=0;
            for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
                int b=map[i+dz*n+dx];
                if(b==1)water++;
                if(b==0||b==3||b==5)land++;
            }
            if(water==0||land<3)continue;
            int s=(v==5?4:v==3?2:0)*n*n+land*n-(x-n/2)*(x-n/2)-(z-n/2)*(z-n/2);
            if(s>score){best=i;score=s;}
        }
        return best;
    }
    public static int remaining(int used){return Math.max(0,PARTY-Math.max(0,used));}
    public static boolean near(double dx,double dz,int radius){
        double r=radius+BUFFER;
        return dx*dx+dz*dz<=r*r;
    }
}
