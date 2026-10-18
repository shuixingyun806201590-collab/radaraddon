package com.yourname.radaraddon.pbk;
/** Arcade balance, in Minecraft blocks/ticks/health points; no real-world engineering parameters. */
public final class PbkRules {
    public static final int SUBMUNITIONS=15, ARM_TICKS=16, MAX_AGE=2400, OPEN_TICKS=12;
    public static final double AIRBURST_HEIGHT=24, RADIUS=6;
    public static final float MAX_DAMAGE=40;
    private PbkRules(){}
    public static float damage(double distance,int ironBlocks){
        if(!Double.isFinite(distance)||distance<0||distance>=RADIUS||ironBlocks<0||ironBlocks>=3)return 0;
        return (float)(MAX_DAMAGE*(1-distance/RADIUS)*(ironBlocks==0?1:ironBlocks==1?.8:.55));
    }
    public static boolean canOpen(int age,double descent,double height){
        return age>=ARM_TICKS&&descent<0&&height>=0&&height<=AIRBURST_HEIGHT;
    }
}
