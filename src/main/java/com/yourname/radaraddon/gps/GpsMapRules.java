package com.yourname.radaraddon.gps;

/** Pure bounded wire/work policy; no world reads and no seed on the wire. */
public final class GpsMapRules {
    public static final int SIDE=8, SAMPLES=SIDE*SIDE, MAX_PENDING=32, MAX_CLIENT_PENDING=4;
    public static final int MAX_RANGE=65_536;
    public static final byte OK=0, UNSUPPORTED=1, BUSY=2, OUTSIDE=3, FAILED=4;
    private GpsMapRules() {}
    public static boolean step(int step){return step>=1&&step<=256&&(step&(step-1))==0;}
    public static int origin(int world,int step){return Math.floorDiv(world,step*SIDE)*step*SIDE;}
    public static boolean tile(int x,int z,int step){
        if(!step(step))return false;
        int span=step*SIDE;
        return x%span==0&&z%span==0&&x>=-30_000_000&&z>=-30_000_000
                &&(long)x+span<=30_000_000&&(long)z+span<=30_000_000;
    }
    /** Compiled once (spark 11-03: String.matches compiled it on every sampled player turn). Same regex, same answer. */
    private static final java.util.regex.Pattern DIMENSION=java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
    public static boolean dimension(String value){return value!=null&&value.length()<=128&&DIMENSION.matcher(value).matches();}
    public static boolean inRange(double px,double pz,int x,int z,int step){
        return Double.isFinite(px)&&Double.isFinite(pz)&&tile(x,z,step)
                &&Math.abs((x+step*SIDE*.5)-px)<=MAX_RANGE&&Math.abs((z+step*SIDE*.5)-pz)<=MAX_RANGE;
    }
}
