package com.yourname.radaraddon.ecs2;

import java.util.List;

/**
 * Everything the ECS-2 screen needs beyond the main ECS track packet. Positions are relative to the
 * console so a shipyard far coordinate never reaches the client.
 * @param stats fired VLS, fired SAM, CIWS engagements, RCWS engagements, hits, gun kills, misses, lost,
 *              superseded, hit rate % (-1 none)
 */
public record Ecs2Frame(int[] doctrine, int mode, boolean customSaved, List<EcsFrameTrack> tracks,
                        List<EcsFrameCard> cards, List<EcsShooterState> shooters,
                        List<EcsFrameInterceptor> interceptors, List<EcsFlash> flashes, List<EcsLogEntry> log,
                        long[] stats, int[] tally, List<EcsAntennaOption> antennas, long logSeq) {
    public static final int MAX_TRACKS = 64, MAX_CARDS = 16, MAX_SHOOTERS = EcsShooterState.MAX,
            MAX_INTERCEPTORS = 16, MAX_FLASHES = EcsEventLog.MAX_FLASH, MAX_LOG = 16, MAX_ANTENNAS = 8,
            STATS = 10, MAX_TALLY = 32;

    public static Ecs2Frame empty() {
        return new Ecs2Frame(new EcsDoctrine().encode(), 0, false, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), new long[STATS], new int[0], List.of(), 0);
    }
}
