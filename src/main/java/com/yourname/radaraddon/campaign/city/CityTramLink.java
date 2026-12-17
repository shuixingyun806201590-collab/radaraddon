package com.yourname.radaraddon.campaign.city;

/** A former contact or cross wire at the original street sample's height and axis. */
public record CityTramLink(int x, int y, int z, boolean alongX) {
    String state() {
        return alongX ? "minecraft:chain[axis=x]" : "minecraft:chain[axis=z]";
    }
}
