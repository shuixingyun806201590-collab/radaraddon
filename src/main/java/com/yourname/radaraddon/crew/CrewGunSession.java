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
    final CrewWeaponInventory weapons=new CrewWeaponInventory();
    CrewArmamentStore armament;
    final java.util.Map<UUID,Long> weaponRequestAt=new java.util.HashMap<>();
    final java.util.Map<UUID,Integer> weaponPages=new java.util.HashMap<>();
    boolean weaponDirty;
    long weaponEpoch;
    @Nullable UUID controller;
    int fireSeen, ammoSeen;
    long pendingSince = Long.MIN_VALUE;
    boolean wantHe;
    long ammoRequestAt = Long.MIN_VALUE;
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
    /**
     * SCOPE-M1 (card 3.3): the M1 sight's stored range (battlesight until the first good lase; X + wheel sets it by hand), the
     * lead velocity laid with (world m/s; zero = no lead), the last lase and its tick, the tracking memory. Session-scoped: the
     * four P3 exits drop them with the session (TK-018 #1, #3).
     */
    int laseRange = CrewLaser.BATTLESIGHT;
    double[] leadVel = new double[3];
    @Nullable CrewLaseResult lastLase;
    long lastLaseAt = Long.MIN_VALUE / 2;
    final CrewLeadTracker tracker = new CrewLeadTracker();
    /** The optics were an M1 sight last tick (a change resets the range and the lead). */
    boolean m1;
    /** Review 8.6 L2: optics reads in a row that disagree with {@link #m1} (a chunk loading / unloading must not reset it). */
    int m1Flip;
    /**
     * CREW-DES-1: the commander's designated point (world; null = none), when it began, who designated, the gunner (controller)
     * then and his line (null: nobody at the sight), the ticks in a row the gun has been on it. Session-scoped (dropped with it).
     */
    @Nullable net.minecraft.world.phys.Vec3 designate;
    long designatedAt;
    @Nullable UUID designatedBy, designateGunner;
    @Nullable double[] designateLine;
    int designateHeld;
    /** CREW-DES-1 (user 11-24 commander takeover): last tick's gunner kind (CrewGun.GUNNER_*) and whether someone was at the sight. */
    int gunnerKind;
    boolean ctlSeen;

    void clearDesignate() {
        designate = null;
        designatedBy = designateGunner = null;
        designateLine = null;
        designateHeld = 0;
    }
}
