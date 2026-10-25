package com.yourname.radaraddon.campaign.client;

/**
 * One siren tower of the nuke-intercept siren (NukeSirenSound): where it stands, when it starts (wall seconds, ContestHud.now), its
 * pitch, the segment playing (-1 waiting, 0 wind-up, 1 loop, 2 wind-down, 3 done) and when it is to wind down (-1 not yet).
 * Top-level class (client tick data).
 */
final class NukeSirenTower {
    final double x, y, z, pitch;
    double startAt, endAt = -1;
    NukeSirenSound playing;
    int seg = -1;

    NukeSirenTower(double x, double y, double z, double pitch, double startAt) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.pitch = pitch;
        this.startAt = startAt;
    }
}
