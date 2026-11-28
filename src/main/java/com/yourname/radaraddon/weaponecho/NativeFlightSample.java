package com.yourname.radaraddon.weaponecho;

import java.util.UUID;

/** A stamped motion sample belongs to one specific incarnation of a tracked game entity. */
public record NativeFlightSample(int entityId, UUID uuid, double x, double y, double z,
                                 float vx, float vy, float vz) {
    public boolean valid() {
        return uuid != null && WeaponEchoPolicy.validPosition(x, y, z)
                && Float.isFinite(vx) && Float.isFinite(vy) && Float.isFinite(vz);
    }
}
