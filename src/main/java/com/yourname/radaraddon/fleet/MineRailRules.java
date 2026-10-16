package com.yourname.radaraddon.fleet;
/** Game animation clock, not real deployment parameters. */
public final class MineRailRules {
 public static final int SPAWN=54,END=80,SCAN_BUDGET=8;
 private MineRailRules(){}
 private static float smooth(float t){t=Math.max(0,Math.min(1,t));return t*t*(3-2*t);}
 public static float gate(float age){return age<0?0:age<14?smooth(age/14):age<62?1:smooth((76-age)/14);}
 // Rolling cart accelerates to .05 blocks/tick at the release lip; the entity inherits this speed.
 public static float departure(float age){float t=Math.max(0,Math.min(1,(age-14)/40));return t*t;}
 public static float advance(float age){return smooth((age-SPAWN)/(END-SPAWN));}
}
