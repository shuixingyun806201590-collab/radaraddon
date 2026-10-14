package com.yourname.radaraddon.eo;

import net.minecraft.world.phys.Vec3;

/** Cached observations; hidden targets are extrapolated from these values, never queried for truth. */
final class OpticalFlightState {
    final WeaponLaunchContext context;
    Vec3 point, velocity;
    long observedTick, checkedTick = Long.MIN_VALUE, guidedTick = Long.MIN_VALUE;
    boolean lost, captured;
    Vec3 manualDirection;
    long manualExpires = Long.MIN_VALUE;
    OpticalFlightState(WeaponLaunchContext context) {
        this.context = context;
        point = context.mode() == WeaponSeekerMode.LASER && !context.podCue() ? null : context.aim();
        velocity = context.targetVelocity(); observedTick = context.observedTick();
    }
}
