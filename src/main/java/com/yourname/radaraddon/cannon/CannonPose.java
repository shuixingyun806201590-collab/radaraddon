package com.yourname.radaraddon.cannon;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Muzzle and unit axes in the same frame as the mounting entity. */
public record CannonPose(Vec3 tip, Vec3 forward, Vec3 right) {
    public static Quaternionf fromNorth(Direction facing) {
        var q = new Quaternionf();
        return switch (facing) {
            case NORTH -> q;
            case SOUTH -> q.rotateY((float)Math.PI);
            case EAST -> q.rotateY((float)(-Math.PI/2));
            case WEST -> q.rotateY((float)(Math.PI/2));
            case UP -> q.rotateX((float)(Math.PI/2));
            case DOWN -> q.rotateX((float)(-Math.PI/2));
        };
    }

    static CannonPose mounted(Vec3 base, Vec3 tip, Vec3 axis, Vec3 right, MountedCannonTransform rotation) {
        // The entity stands at the bottom centre. Rotate about the cell centre, before adding the large yard translation.
        Vec3 point = base.add(0,.5,0).add(rotation.rotate(tip.subtract(.5,.5,.5),1));
        return new CannonPose(point, rotation.rotate(axis,1).normalize(), rotation.rotate(right,1).normalize());
    }
}
