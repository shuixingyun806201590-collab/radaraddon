package com.yourname.radaraddon.eo;

import net.minecraft.world.phys.Vec3;

/** A live PT/AREA sample for the seat pilot. Velocity is in blocks per second. */
public record TurretLock(OpticalTargetRef target, Vec3 position, Vec3 velocity) {
    public static boolean measured(OpticalTrack track, long now, long ownShip) {
        if (track == null || !track.valid(now)) return false;
        var ref = track.target();
        return ref != null && switch (ref.kind()) {
            case WORLD_POINT, ENTITY -> true;
            case SHIP -> ref.shipId() != ownShip;
            case MUNITION -> false;
        };
    }
}
