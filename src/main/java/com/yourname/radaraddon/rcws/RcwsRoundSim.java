package com.yourname.radaraddon.rcws;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Chunk and living-scan helpers with no Minecraft types. */
public final class RcwsRoundSim {

    private RcwsRoundSim() {}

    public record Seg(RcwsRound round, RcwsBallistics.Vec3d p0, RcwsBallistics.Vec3d p1, RcwsBallistics.Step step) {}

    public interface Chunks {
        boolean loaded(int blockX, int blockZ);

        default void requestLoad(int blockX, int blockZ) {}
    }

    @FunctionalInterface
    public interface LivingQuery {
        void query(RcwsBallistics.Aabb box);
    }

    public static boolean chunksReady(RcwsBallistics.Vec3d p0, RcwsBallistics.Vec3d p1, Chunks chunks) {
        if (p0 == null || p1 == null || chunks == null) return false;
        int x0 = floor(p0.x());
        int z0 = floor(p0.z());
        int x1 = floor(p1.x());
        int z1 = floor(p1.z());
        return chunks.loaded(x0, z0) && chunks.loaded(x1, z1);
    }

    public static Map<RcwsStationKey, RcwsBallistics.Aabb> stationBoxes(List<Seg> segs, double pad) {
        Map<RcwsStationKey, RcwsBallistics.Aabb> boxes = new LinkedHashMap<>();
        if (segs == null) return boxes;
        for (Seg s : segs) {
            if (s == null || s.round() == null || s.p0() == null || s.p1() == null) continue;
            RcwsBallistics.Aabb box = RcwsBallistics.Aabb.segment(s.p0(), s.p1()).inflate(pad);
            boxes.merge(s.round().sourceKey, box, RcwsBallistics.Aabb::union);
        }
        return boxes;
    }

    public static int queryStations(List<Seg> segs, LivingQuery query) {
        if (query == null) return 0;
        int n = 0;
        for (RcwsBallistics.Aabb box : stationBoxes(segs, 1.0).values()) {
            query.query(box);
            n++;
        }
        return n;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
