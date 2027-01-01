package com.yourname.radaraddon.client;

/** North is negative Z. The paper brief and in-flight cue use the same compass. */
public final class DailyMissionBearing {
    private static final String[] NAMES={"北","东北","东","东南","南","西南","西","西北"};

    private DailyMissionBearing() {}

    public static int degrees(double dx,double dz) {
        return Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(dx,-dz))),360);
    }

    public static String compass(int degrees) {
        int d=Math.floorMod(degrees,360);
        return (d<10 ? "00" : d<100 ? "0" : "")+d+"° ("+NAMES[((d+22)/45)%8]+")";
    }

    public static String range(double dx,double dz) {
        long metres=Math.round(Math.hypot(dx,dz));
        if (metres<1000) return metres+" m";
        long tenths=(metres+50)/100;
        return tenths/10+"."+tenths%10+" km";
    }
}
