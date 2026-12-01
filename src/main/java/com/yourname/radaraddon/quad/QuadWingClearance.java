package com.yourname.radaraddon.quad;

import net.minecraft.world.phys.Vec3;

/** Conservative clearance of the whole folded missile, including a rack that slewed away after launch. */
public final class QuadWingClearance {
    private QuadWingClearance() {}
    public static boolean clear(Vec3 fromEngine,Vec3 axis,int length) {
        if(length<1 || !Double.isFinite(fromEngine.lengthSqr()) || !Double.isFinite(axis.lengthSqr())) return false;
        return fromEngine.dot(axis)>=1.5*length-.5 || fromEngine.lengthSqr()>(2.0*length+1)*(2.0*length+1);
    }
}
