package com.yourname.radaraddon.campaign;

/** Pure landing and candidate ordering rules. Only the caller inspects loaded terrain. */
public final class LandingRules {
    private LandingRules() {}
    public static final int PARTY = 15, BUFFER = 200;
    public static final int CARRIER_RANGE = 300, WAVE_TICKS = 700;

    public static boolean standing(boolean grounded,boolean riding,boolean swimming,boolean underwater){
        return grounded && !riding && !swimming && !underwater;
    }

    @FunctionalInterface public interface Spot { boolean reserve(int x,int y,int z); }

    private static final int[] FRONT={8,10,6,12,4,14,9,7,11,5,13};
    private static final int[] SIDE={0,-2,2,-4,4,-1,1,-3,3};
    private static final int[] HEIGHT={0,1,-1,2,-2};

    /** Try formation rows first, then the two rings immediately around the player. */
    public static void search(double x,int y,double z,double hx,double hz,int count,Spot spot){
        if(count<=0)return;
        for(int d:FRONT)for(int side:SIDE){
            int bx=(int)Math.floor(x+hx*d-hz*side), bz=(int)Math.floor(z+hz*d+hx*side);
            if(column(spot,bx,y,bz) && --count==0)return;
        }
        for(int r=1;r<=2;r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
            if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
            if(column(spot,(int)Math.floor(x)+dx,y,(int)Math.floor(z)+dz) && --count==0)return;
        }
    }
    private static boolean column(Spot spot,int x,int y,int z){
        for(int dy:HEIGHT)if(spot.reserve(x,y+dy,z))return true;
        return false;
    }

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
