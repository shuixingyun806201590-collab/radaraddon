package com.yourname.radaraddon.rotor;

import net.minecraft.resources.ResourceLocation;

/**
 * Original RadarAddon rotor visuals: light 2–6, heavy 2–6, tail.
 * Legacy resource names stay stable for existing saves and resource packs.
 */
public enum RotorKind {
    HELI_2(2, Family.LIGHT, "heli_rotor", 1.00, 0.15, 1.00f),
    HELI_3(3, Family.LIGHT, "heli_rotor_3_blade", 1.10, 0.17, 1.00f),
    HELI_4(4, Family.LIGHT, "heli_rotor_4_blade", 1.20, 0.19, 1.02f),
    HELI_5(5, Family.LIGHT, "heli_rotor_5_blade", 1.30, 0.21, 1.04f),
    HELI_6(6, Family.LIGHT, "heli_rotor_6_blade", 1.40, 0.23, 1.06f),

    LARGE_2(2, Family.HEAVY, "large_heli_rotor", 1.85, 0.28, 1.35f),
    LARGE_3(3, Family.HEAVY, "large_heli_rotor_3_blade", 2.05, 0.30, 1.35f),
    LARGE_4(4, Family.HEAVY, "large_heli_rotor_4_blade", 2.25, 0.33, 1.38f),
    LARGE_5(5, Family.HEAVY, "large_heli_rotor_5_blade", 2.45, 0.36, 1.40f),
    LARGE_6(6, Family.HEAVY, "large_heli_rotor_6_blade", 2.65, 0.39, 1.42f),

    TAIL(2, Family.TAIL, "tail_rotor", 0.45, 1.00, 1.60f);

    public enum Family { LIGHT, HEAVY, TAIL }

    public final int blades;
    public final Family family;
    public final String id;
    public final double liftMult;
    public final double yawTorqueMult;
    public final float rpmMult;

    RotorKind(int blades, Family family, String id, double liftMult, double yawTorqueMult, float rpmMult) {
        this.blades = blades;
        this.family = family;
        this.id = id;
        this.liftMult = liftMult;
        this.yawTorqueMult = yawTorqueMult;
        this.rpmMult = rpmMult;
    }

    public boolean isTail() {
        return family == Family.TAIL;
    }

    public boolean isLarge() {
        return family == Family.HEAVY;
    }

    /** Create 应力冲击（SU），桨越多 / 越大越吃应力。 */
    public float stressSu() {
        if (isTail()) return 4f;
        return (isLarge() ? 5.5f : 3.0f) * blades;
    }

    /** Base geo file name without path/extension, e.g. {@code 3bladelightrotor}. */
    public String geoStem() {
        return switch (family) {
            case LIGHT -> blades + "bladelightrotor";
            case HEAVY -> blades + "bladeheavyrotor";
            case TAIL -> "2bladecontrolrotor";
        };
    }

    public ResourceLocation geoModel() {
        return new ResourceLocation("radaraddon", "geo/rotor/" + geoStem() + ".geo.json");
    }

    public ResourceLocation geoAnimation() {
        return new ResourceLocation("radaraddon", "animations/rotor/" + geoStem() + ".animation.json");
    }

    public ResourceLocation geoTexture() {
        String tex = switch (family) {
            case LIGHT -> "textures/block/rotor/modularbladehelirotor.png";
            case HEAVY -> "textures/block/rotor/largemodularbladehelirotor.png";
            case TAIL -> "textures/block/rotor/controlrotor.png";
        };
        return new ResourceLocation("radaraddon", tex);
    }

    public String itemTexturePath() {
        return switch (family) {
            case LIGHT -> "radaraddon:item/rotor/helirotor";
            case HEAVY -> "radaraddon:item/rotor/largerotor";
            case TAIL -> "radaraddon:item/rotor/controlrotor";
        };
    }
}
