package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontSector;
import net.minecraft.core.BlockPos;

/** A physical approach uses short navigation legs and one moving local window.
 * Waiting for terrain, the opposite side or the build queue cannot advance a hull. */
final class FrontTankMarch {
    private FrontTankMarch(){}

    static boolean left(FrontSector area, int slot) {
        return ((area.key() & 1) == 0) != (slot == 2);
    }

    // The intermediate trenches span the whole section. Go around the
    // end before heading to the front. Each leg still uses the regular
    // collision, loaded terrain and player takeover checks.
    static BlockPos flank(FrontSector area, int slot, int side, int depth) {
        var e = area.edge();
        int k = left(area,slot) ? area.from()-26 : area.to()+25;
        double rise = e.minor(e.bx(),e.bz()) - e.minor(e.ax(),e.az());
        double scale = Math.hypot(1, rise/(e.hi()-e.lo()));
        int m = e.at(k) + side*(int)Math.round(depth*scale);
        return new BlockPos(e.x(k,m),0,e.z(k,m));
    }

    static double fraction(double distance) {
        return distance<=32?1:28/distance;
    }
    static boolean canDeploy(boolean oppositeReady, long heldSince, long now) {
        return oppositeReady || now - heldSince >= 40;
    }
}
