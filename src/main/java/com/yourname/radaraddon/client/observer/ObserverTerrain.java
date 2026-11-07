package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiPredicate;

/** Loaded-only camera rays. Unknown terrain is never interpreted as an unobstructed view. */
public final class ObserverTerrain {
    public static final double MAX_RAY_LENGTH = 2048;
    public static final int MAX_SECTION_STEPS = 256;
    public static final int MAX_COLUMN_QUERIES = 512;
    public static final double CLEARANCE = .35;
    private static final double MAX_COORDINATE = 30_000_000;
    private static final double T_EPSILON = 1e-12;

    private ObserverTerrain() {}

    /** Null means unavailable, over budget, or no room before the first obstruction. */
    public static Vec3 clip(ClientLevel level, Vec3 from, Vec3 to) {
        return clip(level,from,to,null);
    }
    static Vec3 clip(ClientLevel level,Vec3 from,Vec3 to,Runnable unavailable) {
        if (level == null || !VsPhysics.isLiveLevel(level)
                || !ready(from, to, (x, z) -> level.getChunkSource().getChunkNow(x, z) != null)){
            if(unavailable!=null)unavailable.run();
            return null;
        }
        var hit = WorldShipRayClip.clipWorld(level, from, to);
        if (hit == null) {
            if(unavailable!=null)unavailable.run();
            return null;
        }
        if (hit.miss()) return to;
        Vec3 at = hit.location();
        if (!finite(at)) return null;
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double length = Math.hypot(Math.hypot(dx, dy), dz);
        double ux = dx / length, uy = dy / length, uz = dz / length;
        double ax = at.x - from.x, ay = at.y - from.y, az = at.z - from.z;
        double along = ax * ux + ay * uy + az * uz;
        if (!Double.isFinite(along) || along <= CLEARANCE || along > length + 1e-6
                || Math.hypot(Math.hypot(ax - ux * along, ay - uy * along), az - uz * along) > 1e-5) return null;
        return from.add(ux * (along - CLEARANCE), uy * (along - CLEARANCE), uz * (along - CLEARANCE));
    }

    /**
     * Conservative supercover of every column touched by the segment, including both sides
     * of grid lines and all four columns at corners. This is traversal, not sparse sampling.
     * The section bound also covers the delegated world's three-axis 1024-step DDA.
     */
    public static boolean ready(Vec3 from, Vec3 to, BiPredicate<Integer, Integer> loaded) {
        if (!finite(from) || !finite(to) || loaded == null) return false;
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double length = Math.hypot(Math.hypot(dx, dy), dz);
        if (!Double.isFinite(length) || length < 1e-6 || length > MAX_RAY_LENGTH) return false;
        int x = section(from.x), z = section(from.z);
        // Four spare visits cover start/end boundary degeneracy in the delegated DDA.
        long sections = 4L + Math.abs((long) section(to.x) - x)
                + Math.abs((long) section(to.y) - section(from.y))
                + Math.abs((long) section(to.z) - z);
        if (sections > MAX_SECTION_STEPS) return false;
        int sx = dx > 0 ? 1 : dx < 0 ? -1 : 0, sz = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double tx = boundaryTime(from.x, dx, x, sx), tz = boundaryTime(from.z, dz, z, sz);
        double dtx = sx == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dx);
        double dtz = sz == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dz);
        boolean onX = sx == 0 && boundary(from.x), onZ = sz == 0 && boundary(from.z);
        Set<Long> visited = new HashSet<>();
        if (!endpoint(from, loaded, visited) || !endpoint(to, loaded, visited)) return false;
        for (int step = 0; step < MAX_SECTION_STEPS; step++) {
            if (!column(x, z, loaded, visited)
                    || onX && !column(x - 1, z, loaded, visited)
                    || onZ && !column(x, z - 1, loaded, visited)
                    || onX && onZ && !column(x - 1, z - 1, loaded, visited)) return false;
            double next = Math.min(tx, tz);
            if (next > 1 + T_EPSILON) return true;
            boolean crossX = tx <= tz + T_EPSILON, crossZ = tz <= tx + T_EPSILON;
            if (crossX && crossZ && sx != 0 && sz != 0
                    && (!column(x + sx, z, loaded, visited) || !column(x, z + sz, loaded, visited))) return false;
            if (crossX) { x += sx; tx += dtx; }
            if (crossZ) { z += sz; tz += dtz; }
        }
        return false;
    }

    private static boolean endpoint(Vec3 at, BiPredicate<Integer, Integer> loaded, Set<Long> visited) {
        int x = section(at.x), z = section(at.z);
        return column(x, z, loaded, visited)
                && (!boundary(at.x) || column(x - 1, z, loaded, visited))
                && (!boundary(at.z) || column(x, z - 1, loaded, visited))
                && (!boundary(at.x) || !boundary(at.z) || column(x - 1, z - 1, loaded, visited));
    }

    private static boolean column(int x, int z, BiPredicate<Integer, Integer> loaded, Set<Long> visited) {
        long key = ((long) x << 32) ^ (z & 0xffffffffL);
        if (visited.contains(key)) return true;
        if (visited.size() >= MAX_COLUMN_QUERIES || !loaded.test(x, z)) return false;
        visited.add(key);
        return true;
    }

    private static int section(double coordinate) { return (int) Math.floor(coordinate / 16); }
    private static boolean boundary(double coordinate) { return coordinate == Math.floor(coordinate / 16) * 16; }
    private static double boundaryTime(double origin, double delta, int cell, int step) {
        return step == 0 ? Double.POSITIVE_INFINITY : ((cell + (step > 0 ? 1L : 0L)) * 16.0 - origin) / delta;
    }
    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z)
                && Math.abs(p.x) <= MAX_COORDINATE && Math.abs(p.y) <= MAX_COORDINATE && Math.abs(p.z) <= MAX_COORDINATE;
    }
}
