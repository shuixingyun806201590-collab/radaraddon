package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.NukeRules;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;

/** Stalker sight and allegiance policy. All ranges are in blocks. */
final class StalkerSensorRules {
    private StalkerSensorRules() {}

    static double unit(double x) {
        return Double.isFinite(x) ? Math.max(0, Math.min(1, x)) : 0;
    }

    static double vision(double rain, double storm, double haze) {
        double obscurity = Math.max(unit(haze), unit(rain)*(.25+.75*unit(storm)));
        return 56-34*obscurity;
    }

    /** A bound S50 searches both ordinary and front infantry, just like its three mounted guns. */
    static boolean infantry(boolean s50,boolean friendly,int side,boolean front) {
        return SoldierSide.hittable(friendly ? SoldierSide.FRIENDLY : SoldierSide.ENEMY,false,side)
                && (s50 || friendly || front);
    }

    /** The ordinary hand owns route retries and its GRAB_TICKS deadline. A long tail can travel
     * considerably farther than a debug rig's 42 ticks at 0.82 blocks per tick. */
    static boolean timedOut(boolean s50,boolean reaching,long age,int stalled,int handLimit) {
        if (!reaching) return age>140;
        return s50 ? age>handLimit : age>42 || stalled>9;
    }

    // Each priority band must exceed even the outer gun search distance squared (216²).
    static final int PRIORITY_BAND=65536;
    static double priority(double distanceSq,boolean marked,boolean shaken) {
        return distanceSq-(marked ? 2*PRIORITY_BAND : shaken ? PRIORITY_BAND : 0);
    }

    /** Probe the leading priority contact once, then resume this mount's independent search. */
    static int gunIndex(int start,int probe,int count,boolean priority) {
        if (!priority) return (start+probe)%count;
        if (probe==0) return 0;
        return 1+(Math.max(0,start-1)+probe-1)%(count-1);
    }

    static double fallout(double dx, double dz, double radius, long left) {
        return radius > 0 && radius <= 4096 && left > 0
                ? NukeRules.radial(dx,dz,radius)*NukeRules.decay(left) : 0;
    }

    static boolean person(boolean friendly, boolean player, int side, boolean protectedBody,
                          boolean boss, boolean pvp, boolean mayHarm) {
        return SoldierSide.hittable(friendly ? SoldierSide.FRIENDLY : SoldierSide.ENEMY, player, side)
                && LimbStationRules.livingTarget(LimbStationRules.AUTO_PLAYERS | LimbStationRules.AUTO_MOBS,
                        player,true,boss,protectedBody,pvp,mayHarm,protectedBody);
    }

    static final int LIGHT=1, MEDIUM=2, HEAVY=3;
    static int tactic(double mass,double own) {
        if (!(mass>0 && own>0 && Double.isFinite(mass) && Double.isFinite(own))) return 0;
        return mass/own < .35 ? LIGHT : mass/own < .9 ? MEDIUM : HEAVY;
    }

    static int weakPoint(String path) {
        if (path.equals("ammo_magazine") || path.contains("ammunition_rack")) return 0;
        if (path.contains("turret") || path.contains("cannon_mount") || path.contains("breech")
                || path.contains("main_gun") || path.contains("gun_mount") || path.contains("autocannon")) return 1;
        if (path.contains("ai_core") || path.contains("engine") || path.contains("stalker_core")) return 2;
        if (path.contains("seat") || path.contains("cockpit") || path.contains("helm")) return 3;
        if (path.contains("track") || path.contains("limb_base") || path.contains("leg_joint")) return 4;
        return 5;
    }

    static boolean armor(boolean friendly, int side, boolean playerAsset, boolean ally) {
        if (ally) return false;
        // FriendlyArmor uses -1 for campaign tanks, +1 for player support, zero for unregistered hulls.
        return friendly ? side < 0 && !playerAsset : side > 0 || side == 0 && playerAsset;
    }

    static boolean clear(boolean complete, boolean miss, long hitShip, long targetShip) {
        return complete && (targetShip > 0 ? !miss && hitShip == targetShip : miss);
    }
}
