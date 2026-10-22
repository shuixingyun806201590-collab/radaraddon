package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Velocity of ships moved kinematically (static + teleported every tick: campaign shells, user 10-22). A static VS body
 * reports no motion of its own, so {@link VS2ReflectionHelper#getShipVelocity} / {@code getShipOmega} answer from here:
 * launch inertia (BreadMissileVsSafety.applyLaunchInertia), radar Doppler and missile lead all see the computed flight.
 * Blocks/second, world frame; no spin. Top-level class (tick / physics-thread reads).
 */
public final class KinematicShipVelocity {
    private KinematicShipVelocity() {}

    private static final Map<Long, Vec3> VELOCITY = new ConcurrentHashMap<>();

    public static void put(long shipId, Vec3 velocity) {
        if (shipId > 0L && velocity != null && Double.isFinite(velocity.lengthSqr())) VELOCITY.put(shipId, velocity);
    }

    public static void remove(long shipId) {
        VELOCITY.remove(shipId);
    }

    /** Null = not a kinematic ship (use VS's own value). */
    public static Vec3 get(long shipId) {
        return shipId > 0L ? VELOCITY.get(shipId) : null;
    }

    public static boolean has(long shipId) {
        return shipId > 0L && VELOCITY.containsKey(shipId);
    }

    public static boolean isEmpty() {
        return VELOCITY.isEmpty();
    }

    public static void clear() {
        VELOCITY.clear();
    }
}
