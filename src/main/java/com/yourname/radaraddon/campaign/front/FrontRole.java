package com.yourname.radaraddon.campaign.front;

/** Stable across stage upgrades, including negative strip coordinates. */
public enum FrontRole {
    LIGHT, HEAVY, GROUND;

    public static FrontRole of(int index) {
        return switch (Math.floorMod(index, 3)) {
            case 0 -> LIGHT;
            case 1 -> HEAVY;
            default -> GROUND;
        };
    }
}
