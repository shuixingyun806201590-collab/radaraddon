package com.yourname.radaraddon.eo;

/** Explicit takeover still requires access to the physical station. */
public final class EoControlAccessPolicy {
    private EoControlAccessPolicy() {}
    public static boolean mayTakeover(boolean explicit, boolean usable, boolean op, boolean allied, boolean sameVehicle) {
        return explicit && usable && (op || allied || sameVehicle);
    }
}
