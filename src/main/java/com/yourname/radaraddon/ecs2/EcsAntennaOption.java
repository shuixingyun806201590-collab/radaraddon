package com.yourname.radaraddon.ecs2;

/**
 * One physical antenna the console could bind, as the antenna page shows it.
 * @param key        packed block position
 * @param rangeM     detection range with its feed / aperture
 * @param drive      0 spin (360°), 1 sector, 2 stare
 * @param reason     why it cannot be bound now (an {@link EcsRejectReason}-like code: 0 ok, see {@link EcsAntennaPick})
 */
public record EcsAntennaOption(long key, String callsign, float distM, float rangeM, int drive, boolean sameShip,
                               boolean feed, boolean busy, boolean canBind, boolean bound, int score, int reason) {}
