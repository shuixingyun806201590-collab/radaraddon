package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.world.phys.Vec3;

/** The station's own VS ship, read through the existing transform helpers. Null when a transform fails. */
public final class RcwsShipFrame implements RcwsAimFrame {

    private final Object ship;

    public RcwsShipFrame(Object ship) {
        this.ship = ship;
    }

    @Override
    public RcwsBallistics.Vec3d dirToWorld(RcwsBallistics.Vec3d local) {
        if (local == null) return null;
        return v(VS2ReflectionHelper.transformDirectionToWorld(ship, local.x(), local.y(), local.z()));
    }

    /** World → shipyard is affine; the difference of two mapped points is the rotation alone. */
    @Override
    public RcwsBallistics.Vec3d dirToLocal(RcwsBallistics.Vec3d world) {
        if (world == null) return null;
        Vec3 origin = VS2ReflectionHelper.getShipPos(ship);
        if (origin == null) origin = Vec3.ZERO;
        Vec3 a = VS2ReflectionHelper.worldPosToShipyard(ship, origin.x, origin.y, origin.z);
        Vec3 b = VS2ReflectionHelper.worldPosToShipyard(ship,
                origin.x + world.x(), origin.y + world.y(), origin.z + world.z());
        if (a == null || b == null) return null;
        return new RcwsBallistics.Vec3d(b.x - a.x, b.y - a.y, b.z - a.z);
    }

    @Override
    public RcwsBallistics.Vec3d pointToWorld(RcwsBallistics.Vec3d yard) {
        if (yard == null) return null;
        return v(VS2ReflectionHelper.shipyardPosToWorld(ship, yard.x(), yard.y(), yard.z()));
    }

    private static RcwsBallistics.Vec3d v(Vec3 p) {
        return p == null ? null : new RcwsBallistics.Vec3d(p.x, p.y, p.z);
    }
}
