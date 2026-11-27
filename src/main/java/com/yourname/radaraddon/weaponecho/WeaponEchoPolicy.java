package com.yourname.radaraddon.weaponecho;
/** Pure limits/ordering used by the renderer and server. No physics. */
public final class WeaponEchoPolicy {
    public static final int MAX_ACTIVE=2048, MAX_BATCH=64, MAX_PROXIES=128, EXPIRE=60, TRACK_GRACE=10;
    private WeaponEchoPolicy(){}
    public static boolean wantsEcho(boolean nativeTracking, boolean logical, long sinceNativeStopped){
        return !nativeTracking&&!logical&&sinceNativeStopped>=TRACK_GRACE;
    }
    public static boolean expired(long elapsed){return elapsed>EXPIRE;}
    public static double fraction(double sample,long previous,long current){
        return current<=previous?1:Math.max(0,Math.min(1,(sample-previous)/(current-previous)));
    }
    public static boolean validPosition(double x,double y,double z){
        return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&Math.abs(x)<=3e7&&Math.abs(z)<=3e7;
    }
    public static boolean nativeDraw(boolean actual,boolean logical){return actual||logical;}
}
