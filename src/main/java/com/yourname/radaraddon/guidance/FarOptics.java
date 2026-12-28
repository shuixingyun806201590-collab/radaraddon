package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.farshell.FarTargets;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class FarOptics {
    private FarOptics() {}

    /** Pass the first real obstruction as end. Do not query beyond it or accept a stale shell. */
    public static Vec3 pick(Level level, Vec3 start, Vec3 end) {
        if (level == null || start == null || end == null) return null;
        long id = FarTargets.pick(level, start, end);
        if (id <= 0) return null;
        Vec3 point = FarTargets.position(level, id);
        return point != null && Double.isFinite(point.lengthSqr()) ? point : null;
    }
}
