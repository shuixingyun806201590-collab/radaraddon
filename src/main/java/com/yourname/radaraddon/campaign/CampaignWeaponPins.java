package com.yourname.radaraddon.campaign;

import java.util.HashSet;
import java.util.Set;

/** Server-thread snapshot of live weapon dependencies; never persisted or sent to a pilot/client. */
final class CampaignWeaponPins {
    final long tick;
    final Set<Long> ships = new HashSet<>();
    final Set<Long> contacts = new HashSet<>();
    CampaignWeaponPins(long tick) { this.tick = tick; }
}
