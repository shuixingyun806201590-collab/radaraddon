package com.yourname.radaraddon.eo;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * Source identity, code and cooperation group are distinct from radar IFF.
 * ownerShip: VS ship carrying the designator (0 = world/handheld); station: true for EO pods/wingman stations
 * (the single publication path for pod lasers since EO-R1), false for bridged handheld/gun designators.
 */
public record OpticalLaserSpot(UUID sourceId, int code, int group, Vec3 origin, Vec3 point,
                               OpticalTargetRef target, long tick, UUID operator, long ownerShip, boolean station) {
    /** Bridged designator without a known carrier (ownerShip 0, not an EO station). */
    public OpticalLaserSpot(UUID sourceId, int code, int group, Vec3 origin, Vec3 point, OpticalTargetRef target, long tick, UUID operator) {
        this(sourceId, code, group, origin, point, target, tick, operator, 0L, false);
    }
}

