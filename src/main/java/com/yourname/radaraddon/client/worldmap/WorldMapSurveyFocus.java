package com.yourname.radaraddon.client.worldmap;

import java.util.List;

/**
 * Extra places the GPS background survey visits (OBS-05): while a replay records, ReplayRecorder posts the recorded hulls' {x, z} each
 * frame and WorldMapEngine's background slots alternate between the player and these, round robin. Empty when nothing records. Pure, client
 * thread. Top-level class.
 */
public final class WorldMapSurveyFocus {
    private static volatile List<double[]> points = List.of();

    private WorldMapSurveyFocus() {
    }

    public static void set(List<double[]> where) {
        points = where == null ? List.of() : List.copyOf(where);
    }

    /** The cursor-th point (round robin), or null when there are none. */
    public static double[] point(int cursor) {
        List<double[]> p = points;
        return p.isEmpty() ? null : p.get(Math.floorMod(cursor, p.size()));
    }
}
