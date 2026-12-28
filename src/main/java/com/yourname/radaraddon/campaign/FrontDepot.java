package com.yourname.radaraddon.campaign;

/** An operational, player-owned FOB in overworld coordinates. Zero stock cannot project supply. */
public record FrontDepot(double x, double z, int health) {
    public FrontDepot {
        health = Math.max(0, Math.min(100, health));
    }
}
