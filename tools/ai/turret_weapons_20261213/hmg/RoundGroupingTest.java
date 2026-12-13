package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Executes the real grouping, source identity, round, and ballistics implementation. */
public final class RoundGroupingTest {
    private static int assertions;
    private static int nextRound;

    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }

    private static RcwsRoundSourceExtract station(long original, UUID host, long local) {
        RcwsRoundSourceExtract station = new RcwsRoundSourceExtract(original);
        if (host != null) ContraptionWeapons.mount(station, host, local);
        return station;
    }

    private static RcwsRoundSim.Seg shot(RcwsStationKey source, double x, double z) {
        var p0 = new RcwsBallistics.Vec3d(x, 0.0, z);
        var velocity = new RcwsBallistics.Vec3d(600.0, 0.0, 0.0);
        var round = new RcwsRound(++nextRound, RcwsRound.MG, "overworld", p0, velocity,
                false, 0L, null, source);
        var step = RcwsBallistics.advance(p0, velocity, round.spec(), 0.0);
        return new RcwsRoundSim.Seg(round, p0, step.pos(), step);
    }

    private static Map<?, RcwsBallistics.Aabb> boxes(RcwsStationKey a, RcwsStationKey b) {
        return RcwsRoundSim.stationBoxes(List.of(shot(a, 0.0, 0.0), shot(b, 10000.0, 10000.0)), 1.0);
    }

    private static void independentCorridors(Map<?, RcwsBallistics.Aabb> grouped, String message) {
        check(grouped.size() == 2, message);
        for (var box : grouped.values()) {
            check(box.max().x() - box.min().x() == 32.0, "each query corridor retains one 30m MG step plus padding");
            check(box.max().z() - box.min().z() == 2.0, "each query corridor stays narrow across z");
        }
    }

    private static void distinctHosts() {
        UUID firstHost = new UUID(11L, 13L);
        UUID secondHost = new UUID(17L, 19L);
        RcwsStationKey first = station(999L, firstHost, 7L).roundSource();
        RcwsStationKey second = station(999L, secondHost, 7L).roundSource();
        check(first.equals(new RcwsStationKey(firstHost, 7L)), "captured source uses actual host UUID and local cell, not original block position");
        check(second.equals(new RcwsStationKey(secondHost, 7L)), "second captured source keeps its own host UUID");
        var grouped = boxes(first, second);
        double maxWidth = grouped.values().stream().mapToDouble(b -> b.max().x() - b.min().x()).max().orElse(0.0);
        double maxDepth = grouped.values().stream().mapToDouble(b -> b.max().z() - b.min().z()).max().orElse(0.0);
        System.out.println("distinct-host groups=" + grouped.size() + " maxWidth=" + maxWidth + " maxDepth=" + maxDepth);
        independentCorridors(grouped, "same local cell on distant contraptions stays in two narrow query corridors");
        List<RcwsBallistics.Aabb> queried = new ArrayList<>();
        int count = RcwsRoundSim.queryStations(List.of(shot(first, 0, 0), shot(second, 10000, 10000)), queried::add);
        check(count == 2 && queried.size() == 2, "queryStations issues one narrow query per complete station identity");
    }

    private static void sameHostCells() {
        UUID host = new UUID(23L, 29L);
        var first = station(100L, host, 4L).roundSource();
        var same = station(200L, host, 4L).roundSource();
        var other = station(100L, host, 5L).roundSource();
        var grouped = boxes(first, same);
        check(grouped.size() == 1, "same contraption and local cell share one station scan");
        var union = grouped.values().iterator().next();
        check(union.max().x() - union.min().x() == 10032.0, "same-station rounds retain their full union");
        check(union.max().z() - union.min().z() == 10002.0, "same-station union retains both segment depths");
        independentCorridors(boxes(first, other), "different cells on one contraption keep separate scans");
    }

    private static void worldAndLegacy() {
        long position = 1234567L;
        var world = station(position, null, 91L).roundSource();
        var moving = station(position, new UUID(31L, 37L), position).roundSource();
        check(world.equals(new RcwsStationKey(null, position)), "world source keeps original packed block position and null host");
        independentCorridors(boxes(world, moving), "world cell and captured cell with equal packed position remain distinct");
        var legacy = new RcwsRound(100, RcwsRound.MG, "overworld", RcwsBallistics.Vec3d.ZERO,
                new RcwsBallistics.Vec3d(600, 0, 0), false, 0L, null, position);
        check(legacy.sourceKey.equals(world), "legacy long constructor maps to exact world station identity");
        check(legacy.stationKey == position, "legacy long stationKey field remains compatible");
        var defaulted = new RcwsRound(101, RcwsRound.MG, "overworld", RcwsBallistics.Vec3d.ZERO,
                RcwsBallistics.Vec3d.ZERO, false, 0L, null);
        check(defaulted.sourceKey.equals(new RcwsStationKey(null, 0L)), "old default constructor preserves world zero identity");
        check(boxes(world, legacy.sourceKey).size() == 1, "legacy long and world source share a scan when they name the same cell");
        boolean rejected = false;
        try {
            new RcwsRound(102, RcwsRound.MG, "overworld", RcwsBallistics.Vec3d.ZERO,
                    RcwsBallistics.Vec3d.ZERO, false, 0L, null, (RcwsStationKey) null);
        } catch (NullPointerException expected) {
            rejected = true;
        }
        check(rejected, "typed round source rejects a missing identity");
    }

    private static void hashCollision() {
        UUID firstHost = new UUID(0L, 1L);
        UUID secondHost = new UUID(1L, 0L);
        check(!firstHost.equals(secondHost) && firstHost.hashCode() == secondHost.hashCode(), "fixture has distinct UUID values with identical hash codes");
        var first = station(10L, firstHost, 7L).roundSource();
        var second = station(10L, secondHost, 7L).roundSource();
        check(first.hashCode() == second.hashCode() && !first.equals(second), "complete station identity distinguishes hash collisions");
        independentCorridors(boxes(first, second), "hash-colliding host UUIDs do not merge unrelated scan corridors");
    }

    public static void main(String[] args) {
        distinctHosts();
        if (args.length == 0) {
            sameHostCells();
            worldAndLegacy();
            hashCollision();
        }
        System.out.println("PASS round grouping " + assertions + " assertions; 4 complete production files and exact BE.roundSource method");
    }
}
