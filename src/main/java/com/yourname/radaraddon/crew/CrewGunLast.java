package com.yourname.radaraddon.crew;

/** CREW-P3: a player's latest sight intent, when it came, for which ship (tick data of {@link CrewGun}). Top-level. */
record CrewGunLast(CrewGunIntent intent, long at, long shipId) {}
