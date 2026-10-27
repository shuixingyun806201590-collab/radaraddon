package com.yourname.radaraddon.client.observer.replay;

import com.yourname.radaraddon.observer.ObserverFeedShip;
import com.yourname.radaraddon.observer.ObserverFeedShot;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The newest server replay feed (OBS-05, ObserverFeedServer) for the recorder: hulls by ship id and the rounds / decoys, both empty once
 * the feed is older than STALE_NANOS (the server stopped, the session ended, a dropped connection). Client thread only. Top-level class.
 */
public final class ReplayFeed {
    static final long STALE_NANOS = 1_500_000_000L;
    private static Map<Long, ObserverFeedShip> ships = Map.of();
    private static List<ObserverFeedShot> shots = List.of();
    private static long receivedAt;

    private ReplayFeed() {
    }

    /** One feed packet's hulls and rounds (ObserverController.acceptFeed, from ObserverClientBridge). */
    public static void accept(List<ObserverFeedShip> feedShips, List<ObserverFeedShot> feedShots) {
        Map<Long, ObserverFeedShip> byId = new HashMap<>();
        for (ObserverFeedShip s : feedShips) byId.put(s.shipId(), s);
        ships = byId;
        shots = List.copyOf(feedShots);
        receivedAt = System.nanoTime();
    }

    public static boolean fresh() {
        return receivedAt != 0 && System.nanoTime() - receivedAt < STALE_NANOS;
    }

    public static Map<Long, ObserverFeedShip> ships() {
        return fresh() ? ships : Map.of();
    }

    public static List<ObserverFeedShot> shots() {
        return fresh() ? shots : List.of();
    }

    public static void clear() {
        ships = Map.of();
        shots = List.of();
        receivedAt = 0;
    }
}
