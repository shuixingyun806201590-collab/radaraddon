package com.yourname.radaraddon.heliircm;

import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Game-only coverage and temporary aim displacement; no world, seeker or flight state is changed. */
public final class HeliIrcmMath {
    public static final double RANGE = 300.0;
    public static final double OFFSET = 48.0;
    public static final double WINGTIP_ELEVATION_DEG = 40.0;
    public static final int POD = 0, WINGTIP = 1;
    private static final double WINGTIP_SLOPE = Math.tan(Math.toRadians(WINGTIP_ELEVATION_DEG));

    private HeliIrcmMath() {}

    /** Angles use the mounted ship's local frame. The service checks RANGE in world space, including scaled ships. */
    public static boolean covers(int kind, Vec3 podLocalPos, Vec3 missileLocalPos, Vec3 outwardLocal) {
        if (!finite(podLocalPos) || !finite(missileLocalPos)) return false;
        Vec3 delta = missileLocalPos.subtract(podLocalPos);
        if (!finite(delta)) return false;
        if (kind == POD) return delta.y <= 0.0;
        if (kind != WINGTIP || !finite(outwardLocal)) return false;
        double outwardLength = Math.hypot(outwardLocal.x, outwardLocal.z);
        if (!(outwardLength > 0.0) || !Double.isFinite(outwardLength)) return false;
        double side = delta.x * (outwardLocal.x / outwardLength) + delta.z * (outwardLocal.z / outwardLength);
        return side >= 0.0 && Math.abs(delta.y) <= Math.hypot(delta.x, delta.z) * WINGTIP_SLOPE;
    }

    /** Stable side per logical missile UUID. Applying this once never moves the real heat source or the fuze. */
    public static Vec3 offsetAim(UUID missileId, Vec3 missileWorldPos, Vec3 realAim) {
        if (missileId == null || !finite(missileWorldPos) || !finite(realAim)) return realAim;
        Vec3 to = realAim.subtract(missileWorldPos);
        double distance = to.lengthSqr();
        if (!Double.isFinite(distance) || distance < 1.0e-12) return realAim;
        double horizontal = Math.hypot(to.x, to.z);
        Vec3 side = horizontal > 1.0e-12 ? new Vec3(to.z / horizontal, 0, -to.x / horizontal) : new Vec3(1, 0, 0);
        long identity = missileId.getMostSignificantBits() ^ missileId.getLeastSignificantBits();
        return realAim.add(side.scale((identity & 1L) == 0 ? OFFSET : -OFFSET));
    }

    private static boolean finite(Vec3 value) {
        return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
}
