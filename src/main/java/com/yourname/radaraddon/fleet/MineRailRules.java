package com.yourname.radaraddon.fleet;
/** Game animation clock, not real deployment parameters. */
public final class MineRailRules {
 public static final int SPAWN=54,END=80,SCAN_BUDGET=8;
 private MineRailRules(){}
 public static float gate(float age){return age<0?0:age<14?age/14:age<62?1:Math.max(0,(76-age)/14);}
 public static float departure(float age){return Math.max(0,Math.min(1,(age-14)/40));}
 public static float advance(float age){return Math.max(0,Math.min(1,(age-SPAWN)/(END-SPAWN)));}
}
