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

    /** Even the outer gun search (vision + 16) fits within one 8192 squared-block band. */
    static double priority(double distanceSq,boolean marked,boolean shaken) {
        return distanceSq-(marked ? 16384 : shaken ? 8192 : 0);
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

    static boolean armor(boolean friendly, int side, boolean playerAsset, boolean ally) {
        if (ally) return false;
        // FriendlyArmor uses -1 for campaign tanks, +1 for player support, zero for unregistered hulls.
        return friendly ? side < 0 && !playerAsset : side > 0 || side == 0 && playerAsset;
    }

    static boolean clear(boolean complete, boolean miss, long hitShip, long targetShip) {
        return complete && (targetShip > 0 ? !miss && hitShip == targetShip : miss);
    }
}
