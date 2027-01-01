package com.yourname.radaraddon.ai.tac;

/** Stateless rules, times in server ticks and distances in blocks. */
public final class HeliRules {
    public static final int SERVICE_TICKS=180*20, LASER_MEMORY=50;
    private HeliRules(){}
    static boolean enRoute(double forward,double range,boolean air,boolean missile,boolean antiAir){
        return forward>=-35 && range <= (air?(antiAir?800:500):missile?900:600);
    }
    static int rank(boolean airborne,boolean infantry,boolean light,boolean clustered,
                    boolean antiAir,boolean antiTank,boolean rockets){
        return rank(airborne,infantry,light,clustered,antiAir,antiTank,rockets,false);
    }
    static int rank(boolean airborne,boolean infantry,boolean light,boolean clustered,
                    boolean antiAir,boolean antiTank,boolean rockets,boolean playerVehicle){
        if(airborne)return antiAir?0:4;
        if(playerVehicle && !infantry)return 0;
        if(antiTank)return infantry?3:1;
        if(rockets)return infantry?(clustered?1:2):light?1:3;
        return infantry?1:light?2:3;
    }
    static int remaining(long finish,long now){
        return (int)Math.min(180,Math.max(0,(finish-now+19)/20));
    }
    public static boolean expired(long last,long now){return last>now || now-last>LASER_MEMORY;}
}
