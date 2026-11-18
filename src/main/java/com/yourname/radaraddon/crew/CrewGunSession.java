package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** CREW-P3: one ship's gun session (tick data of {@link CrewGun}). Top-level. */
final class CrewGunSession {
    /** Laying this tick (GUN). */
    boolean active;
    /** The back end holds the mount for the crew (GUN / IDLE; card review 8.1 B1). */
    boolean held;
    /** User 11-18 Q9: the back end was told the crew holds the gun (take) and not yet that it let go. */
    boolean taking;
    /** The back end this ship's gun is laid through (CrewGun.register: the first that has it present). */
    CrewGunBackend backend = CrewGunBackend.NONE;
    @Nullable UUID controller;
    int fireSeen, ammoSeen;
    long pendingSince = Long.MIN_VALUE;
    boolean wantHe;
    int lastState = -1;
    /** The gun's owner last tick: the crew leaving our AI's gun hands it back without a stop (the AI writes next tick). */
    int lastOwner = CrewGunRules.OWNER_FREE;
    @Nullable ServerLevel level;
    @Nullable Object ship;
    /** CREW-P3S: the gun's optics this tick (the back end's read; NONE = no scope) and its log line. */
    CrewGunOptics optics = CrewGunOptics.NONE;
    @Nullable String opticsLine;
    /** CREW-P3T: the seat the gun is chosen from this tick (CrewGun.gunSeat) and the last sight controller (kept while he sits). */
    @Nullable net.minecraft.core.BlockPos seat;
    @Nullable UUID seatPlayer;
}
