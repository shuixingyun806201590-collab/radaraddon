package com.yourname.radaraddon.campaign;

/** A physical approach uses short navigation legs and one moving local window.
 * Waiting for terrain, the opposite side or the build queue cannot advance a hull. */
final class FrontTankMarch {
    private FrontTankMarch(){}

    static double fraction(double distance) {
        return distance<=32?1:28/distance;
    }
    static boolean canDeploy(boolean oppositeReady, long heldSince, long now) {
        return oppositeReady || now - heldSince >= 40;
    }
}
