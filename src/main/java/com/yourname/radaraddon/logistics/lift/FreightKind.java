package com.yourname.radaraddon.logistics.lift;

/** Registered TAOV schematics. All three are passive render images, never shipyard builds. */
public enum FreightKind {
    TRUCK("radaraddon:truck", 72),
    HELICOPTER("default:ch53-lift", 105),
    PLANE("default:para-transport", 180);

    public final String blueprint;
    public final float health;

    FreightKind(String blueprint, float health) {
        this.blueprint = blueprint;
        this.health = health;
    }
}
