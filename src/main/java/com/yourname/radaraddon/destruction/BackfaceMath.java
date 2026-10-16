package com.yourname.radaraddon.destruction;

/**
 * OP-01 backface effect numbers (game balance, abstract units). A sourced destruction event of power >= 13 that
 * stops in a stack of block layers produces a region effect behind the stack, radius R = min(6, 0.3p) * k, where
 * k shrinks with the toughness left on the incident axis. Pure: no Minecraft types, tested directly.
 */
public final class BackfaceMath {
    private BackfaceMath(){}
    public static final double MIN_POWER=13;
    /** Glass, wool, lamps, planks, buttons and most small parts; iron (9) and stone (6) are not affected. */
    public static final double SOFT_TOUGHNESS=3;
    /** Cells walked along the incident axis before giving up (a thicker stack has no backface effect). */
    public static final int MAX_STACK=8;
    /** BFS cap per run. */
    public static final int MAX_VISITS=4096;

    public static double k(double remT,double power){
        if(!(power>0))return .3;
        return Math.max(.3,1-Math.max(0,remT)/(2*power));
    }
    public static double radius(double power,double k){
        if(!(power>0))return 0;
        return Math.min(6,.3*power)*k;
    }
    public static double entityAmount(double power,double d,double r,double k){
        if(!(r>0)||d>r||d<0)return 0;
        return (4+.8*power)*(1-d/r)*k;
    }
    /** Enough at the centre to break toughness <= 3 (CBC break line 10T <= 30). */
    public static double softDose(double d,double r,double k){
        if(!(r>0)||d>r||d<0)return 0;
        return 40*k*(1-d/r);
    }
    public static int particles(double power){
        return (int)Math.min(120,40+4*Math.max(0,power));
    }
    /** Nausea ticks for an entity at distance d. */
    public static int nauseaTicks(double d,double r){
        if(!(r>0)||d>r)return 0;
        return (int)Math.round(60+40*(1-d/r));
    }
}
