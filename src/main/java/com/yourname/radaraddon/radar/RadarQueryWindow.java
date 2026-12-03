package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.carrier.GhostAircraftRegistry;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.wingman.WingmanContactRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

/** Computational envelope over loaded indices, never a detection range or a chunk-load request. */
public final class RadarQueryWindow {
    private static final Map<ServerLevel, double[]> BOUNDS = new WeakHashMap<>();
    private RadarQueryWindow() {}

    public static double forReceiver(ServerLevel level, Vec3 origin, double referenceRangeM) {
        double minimum = Math.max(40_000.0, Double.isFinite(referenceRangeM) ? referenceRangeM * 4.0 : 40_000.0);
        if (level == null || !finite(origin)) return minimum;
        double[] b = BOUNDS.get(level);
        long now = level.getGameTime();
        if (b == null || b[0] != now) {
            b = new double[]{now, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
            for (var ship : VsShipCache.all(level)) {
                include(b, ship.pos(), Math.max(ship.dx(), Math.max(ship.dy(), ship.dz())) + 512.0);
            }
            for (var ghost : GhostAircraftRegistry.all()) {
                if (ghost.dim().equals(level.dimension().location())) include(b, ghost.pos(), 512.0);
            }
            for (var wingman : WingmanContactRegistry.all(level)) {
                include(b, wingman.pos, 512.0);
            }
            BOUNDS.put(level, b);
        }
        if (!Double.isFinite(b[1])) return minimum;
        double x = Math.max(Math.abs(origin.x - b[1]), Math.abs(origin.x - b[4]));
        double y = Math.max(Math.abs(origin.y - b[2]), Math.abs(origin.y - b[5]));
        double z = Math.max(Math.abs(origin.z - b[3]), Math.abs(origin.z - b[6]));
        double radius = Math.hypot(Math.hypot(x, y), z) + 4096.0;
        return Double.isFinite(radius) ? Math.max(minimum, radius) : minimum;
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z);
    }

    private static void include(double[] b, Vec3 p, double padding) {
        if (!finite(p)) return;
        double r = Double.isFinite(padding) ? Math.max(512.0, padding) : 512.0;
        b[1] = Math.min(b[1], p.x - r); b[2] = Math.min(b[2], p.y - r); b[3] = Math.min(b[3], p.z - r);
        b[4] = Math.max(b[4], p.x + r); b[5] = Math.max(b[5], p.y + r); b[6] = Math.max(b[6], p.z + r);
    }
}
