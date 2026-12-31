package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;

/** One barrel layout for launch and for the receiver fixed behind the barrel cluster. */
final class CannonBores {
    private CannonBores() {}

    static int count(AircraftCannonProfile gun) {
        return switch (gun) {
            case TWIN -> 2;
            case ROTARY_20 -> 6;
            case HEAVY -> 7;
            default -> 1;
        };
    }

    static Vec3 offset(AircraftCannonProfile gun, int bore, Vec3 right, Vec3 up) {
        int n = count(gun);
        if (n == 1) return Vec3.ZERO;
        if (n == 2) return right.scale((bore == 0 ? -1.7 : 1.7) / 16);
        double angle = bore * (2 * Math.PI / n);
        double radius = (n == 6 ? 1.36 : 2.5) / 16;
        return right.scale(radius * Math.cos(angle)).add(up.scale(radius * Math.sin(angle)));
    }

    static Vec3 port(AircraftCannonProfile gun, int bore, Vec3 muzzle, Vec3 forward, Vec3 right) {
        // Preserve carrier scale. The active bore changes, the receiver's ejection port does not.
        Vec3 up = right.cross(forward).normalize().scale(right.length());
        Vec3 center = muzzle.subtract(offset(gun, bore, right, up));
        if (gun == AircraftCannonProfile.BELLY_30)
            return center.subtract(forward.scale(36.0/16)).subtract(right.scale(2.3/16)).subtract(up.scale(2.2/16));
        return center.subtract(forward.scale((gun.halfLength * 2 + 6.5) / 16))
                .add(right.scale(.9/16)).subtract(up.scale((gun.large() ? 4.25 : 3.25) / 16));
    }
}
