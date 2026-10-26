package com.yourname.radaraddon.ecs2;

import java.util.UUID;

/**
 * Planner view of one measured track. Built from the radar memory (never from entity truth after the
 * measurement); {@code vlsOk}/{@code gunOk} say which weapons can physically engage this kind of contact.
 *
 * @param inbound   CPA falls inside the protected area (own hull or the doctrine protect radius)
 * @param closingBpt closing speed toward the console, blocks per tick
 * @param shipId    VS platform id for aircraft / drones, 0 for munitions
 * @param vx        measured velocity, blocks per tick (with x/y/z: the last measurement, never entity truth)
 */
public record EcsTrackView(UUID id, EcsThreatClass cls, int value, double distance, double ttiSec,
                           boolean inbound, boolean closing, double cpaM, double closingBpt, double speedBpt,
                           int ageTicks, boolean authorized, boolean vlsOk, boolean gunOk, long shipId,
                           double x, double y, double z, double vx, double vy, double vz) {
    public boolean air() {
        return cls != null && cls.platform();
    }
}
