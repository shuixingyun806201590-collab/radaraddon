package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (card 3.1, 4-2; TK-018 #17): which real item the QF breech takes next, pure. The breech wants a shot first, then a
 * full cartridge (GroundGunnery.reload asks for {@code cartridge} once the shot is in). HE chosen but none left aboard → an AP
 * shot if there is one (the gun keeps fighting; never an HE shell made up); nothing of the kind → NONE. Top-level.
 */
public final class CrewAmmoRules {
    private CrewAmmoRules() {}

    public static final int NONE = 0, AP = 1, HE = 2, CARTRIDGE = 3;

    /** The item kind to take for this insert, or NONE when the vehicle has none to give. */
    public static int pick(boolean cartridge, boolean he, int ap, int heCount, int carts) {
        if (cartridge) return carts > 0 ? CARTRIDGE : NONE;
        if (he && heCount > 0) return HE;
        return ap > 0 ? AP : NONE;
    }
}
