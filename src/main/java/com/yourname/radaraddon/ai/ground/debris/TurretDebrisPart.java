package com.yourname.radaraddon.ai.ground.debris;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/** Frozen local-to-wreck frame of one real contraption, including the gun's independent elevation. */
public record TurretDebrisPart(Vec3 origin, Vec3 x, Vec3 y, Vec3 z, List<TurretDebrisCell> cells) {
    public TurretDebrisPart { cells = List.copyOf(cells); }
    public Vec3 point(Vec3 local) {
        return origin.add(x.scale(local.x)).add(y.scale(local.y)).add(z.scale(local.z));
    }
    public TurretDebrisPart relativeTo(Vec3 center) {
        return new TurretDebrisPart(origin.subtract(center), x, y, z, cells);
    }
}
