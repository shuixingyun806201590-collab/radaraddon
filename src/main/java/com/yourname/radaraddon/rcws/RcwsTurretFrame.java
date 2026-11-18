package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.turret.TurretFrames;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * PL-023 P1b: a station that is a live block of an active turret ({@link TurretFrames}): its own coordinates as built are
 * first turned with the turret, then handed to the frame of what the turret stands on (ship or ground). The turret's yaw
 * is read at every call, so one frame object stays right while the turret turns. Top-level class.
 */
public final class RcwsTurretFrame implements RcwsAimFrame {

    private final RcwsAimFrame carrier;
    private final Level level;
    private final BlockPos station;

    public RcwsTurretFrame(RcwsAimFrame carrier, Level level, BlockPos station) {
        this.carrier = carrier;
        this.level = level;
        this.station = station.immutable();
    }

    /** {@code carrier} itself unless the station is a live block of an active turret right now. */
    public static RcwsAimFrame wrap(RcwsAimFrame carrier, Level level, BlockPos station) {
        return TurretFrames.ringAt(level, station) == null ? carrier : new RcwsTurretFrame(carrier, level, station);
    }

    @Override
    public RcwsBallistics.Vec3d dirToWorld(RcwsBallistics.Vec3d local) {
        if (local == null) return null;
        return carrier.dirToWorld(v(TurretFrames.direction(level, station, new Vec3(local.x(), local.y(), local.z()), 1.0F)));
    }

    @Override
    public RcwsBallistics.Vec3d dirToLocal(RcwsBallistics.Vec3d world) {
        RcwsBallistics.Vec3d yard = carrier.dirToLocal(world);
        if (yard == null) return null;
        return v(TurretFrames.directionToBuilt(level, station, new Vec3(yard.x(), yard.y(), yard.z()), 1.0F));
    }

    @Override
    public RcwsBallistics.Vec3d pointToWorld(RcwsBallistics.Vec3d yard) {
        if (yard == null) return null;
        return carrier.pointToWorld(v(TurretFrames.point(level, station, new Vec3(yard.x(), yard.y(), yard.z()), 1.0F)));
    }

    private static RcwsBallistics.Vec3d v(Vec3 p) {
        return p == null ? null : new RcwsBallistics.Vec3d(p.x, p.y, p.z);
    }
}
