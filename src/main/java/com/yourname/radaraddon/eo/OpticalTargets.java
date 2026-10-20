package com.yourname.radaraddon.eo;

import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class OpticalTargets {
    private OpticalTargets() {}
    public static boolean exists(ServerLevel level, OpticalTargetRef ref) { return position(level, ref) != null; }
    public static Vec3 position(ServerLevel level, OpticalTargetRef ref) {
        if (!valid(level, ref)) return null;
        if (ref.kind() == OpticalTargetKind.WORLD_POINT) return ref.point();
        if (ref.kind() == OpticalTargetKind.SHIP) return VsPhysics.pointToWorld(VsPhysics.shipById(level, ref.shipId()), ref.point(), false);
        if (ref.kind() == OpticalTargetKind.MUNITION) {
            MunitionRuntime runtime = MunitionRuntime.find(level);
            var handle = runtime == null ? null : runtime.handle(ref.entityId());
            return handle == null ? null : handle.position().add(ref.point());
        }
        Entity e = level.getEntity(ref.entityId());
        return e == null || !e.isAlive() ? null : e.position().add(ref.point());
    }
    /** Middle of a ship's or entity's body in the world; null for a world point or anything unresolved. */
    public static Vec3 bodyCenter(ServerLevel level, OpticalTargetRef ref) {
        if (!valid(level, ref)) return null;
        if (ref.kind() == OpticalTargetKind.SHIP) {
            var box = VsPhysics.worldBounds(VsPhysics.shipById(level, ref.shipId()));
            return box == null ? null : box.getCenter();
        }
        if (ref.kind() == OpticalTargetKind.ENTITY) {
            Entity e = level.getEntity(ref.entityId());
            return e == null || !e.isAlive() ? null : e.getBoundingBox().getCenter();
        }
        return null;
    }
    /** Blocks per second, including angular velocity at a ship's local aim point. */
    public static Vec3 velocity(ServerLevel level, OpticalTargetRef ref) {
        if (!valid(level, ref)) return Vec3.ZERO;
        if (ref.kind() == OpticalTargetKind.SHIP) {
            Object ship = VsPhysics.shipById(level, ref.shipId());
            return VsPhysics.pointVelocity(ship, VsPhysics.pointToWorld(ship, ref.point(), false));
        }
        if (ref.kind() == OpticalTargetKind.MUNITION) {
            MunitionRuntime runtime = MunitionRuntime.find(level);
            var handle = runtime == null ? null : runtime.handle(ref.entityId());
            return handle == null ? Vec3.ZERO : handle.velocity();
        }
        Entity e = ref.kind() == OpticalTargetKind.ENTITY ? level.getEntity(ref.entityId()) : null;
        return e == null ? Vec3.ZERO : e.getDeltaMovement().scale(20);
    }
    private static boolean valid(ServerLevel level, OpticalTargetRef ref) {
        return level != null && ref != null && VsPhysics.isLiveLevel(level) && ref.dimension().equals(level.dimension().location());
    }
}
