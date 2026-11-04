package com.yourname.radaraddon.ecs2;

import java.util.List;

/**
 * Everything the ECS-2 screen needs beyond the main ECS track packet. Positions are relative to the
 * console so a shipyard far coordinate never reaches the client.
 * @param stats fired VLS, fired SAM, CIWS engagements, RCWS engagements, hits, gun kills, misses, lost,
 *              superseded, hit rate % (-1 none)
 * @param hull  own hull footprint for the weapon deployment plan (ECS-UI, channel v2); {@link EcsHullPlan#NONE} on the ground
 * @param vsFlags console switches for its guns (channel v2): 1 = engage hostile TAOV hulls, 2 = engage unknown VS hulls
 */
public record Ecs2Frame(int[] doctrine, int mode, boolean customSaved, List<EcsFrameTrack> tracks,
                        List<EcsFrameCard> cards, List<EcsShooterState> shooters,
                        List<EcsFrameInterceptor> interceptors, List<EcsFlash> flashes, List<EcsLogEntry> log,
                        long[] stats, int[] tally, List<EcsAntennaOption> antennas, long logSeq, EcsHullPlan hull, int vsFlags) {
    public static final int MAX_TRACKS = 64, MAX_CARDS = 16, MAX_SHOOTERS = EcsShooterState.MAX,
            MAX_INTERCEPTORS = 16, MAX_FLASHES = EcsEventLog.MAX_FLASH, MAX_LOG = 16, MAX_ANTENNAS = 8,
            STATS = 10, MAX_TALLY = 32;

    public Ecs2Frame {
        if (hull == null) hull = EcsHullPlan.NONE;
    }

    /** Frame without a hull plan (the station builds it; the console adds the hull). */
    public Ecs2Frame(int[] doctrine, int mode, boolean customSaved, List<EcsFrameTrack> tracks, List<EcsFrameCard> cards,
                     List<EcsShooterState> shooters, List<EcsFrameInterceptor> interceptors, List<EcsFlash> flashes,
                     List<EcsLogEntry> log, long[] stats, int[] tally, List<EcsAntennaOption> antennas, long logSeq) {
        this(doctrine, mode, customSaved, tracks, cards, shooters, interceptors, flashes, log, stats, tally, antennas, logSeq,
                EcsHullPlan.NONE, 0);
    }

    public Ecs2Frame(int[] doctrine, int mode, boolean customSaved, List<EcsFrameTrack> tracks, List<EcsFrameCard> cards,
                     List<EcsShooterState> shooters, List<EcsFrameInterceptor> interceptors, List<EcsFlash> flashes,
                     List<EcsLogEntry> log, long[] stats, int[] tally, List<EcsAntennaOption> antennas, long logSeq,
                     EcsHullPlan hull) {
        this(doctrine, mode, customSaved, tracks, cards, shooters, interceptors, flashes, log, stats, tally, antennas, logSeq, hull, 0);
    }

    public Ecs2Frame withVsFlags(int flags) {
        return new Ecs2Frame(doctrine, mode, customSaved, tracks, cards, shooters, interceptors, flashes, log, stats, tally,
                antennas, logSeq, hull, flags & 3);
    }

    public Ecs2Frame withHull(EcsHullPlan plan) {
        return new Ecs2Frame(doctrine, mode, customSaved, tracks, cards, shooters, interceptors, flashes, log, stats, tally,
                antennas, logSeq, plan, vsFlags);
    }

    public static Ecs2Frame empty() {
        return new Ecs2Frame(new EcsDoctrine().encode(), 0, false, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), new long[STATS], new int[0], List.of(), 0);
    }
}
