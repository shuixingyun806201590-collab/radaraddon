package com.yourname.radaraddon.munition.runtime;

/** Pure admission and client presentation policy. */
public final class MunitionPresentationPolicy {
    private MunitionPresentationPolicy() {}
    public static boolean enabled(boolean explicitOn, boolean operatorOff, boolean defaultOn) {
        return explicitOn || (defaultOn && !operatorOff);
    }
    public static boolean detachedFx(double distanceSquared, boolean chunkLoaded) {
        return Double.isFinite(distanceSquared) && distanceSquared>=0 && (!chunkLoaded || distanceSquared>4096);
    }
}
