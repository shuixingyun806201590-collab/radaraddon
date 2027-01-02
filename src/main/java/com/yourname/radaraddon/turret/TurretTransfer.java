package com.yourname.radaraddon.turret;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Quarter turns between rotor frames. Glue uses cell corners, groups use cell centres. */
final class TurretTransfer {
    final Rotation rotation;
    private final Vec3 source, target;

    TurretTransfer(int size, Direction from, Direction to) {
        rotation = switch ((to.get2DDataValue() - from.get2DDataValue()) & 3) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
        double[] a = TurretRingSpec.centerOffset(size, from);
        double[] b = TurretRingSpec.centerOffset(size, to);
        source = new Vec3(a[0], 0, a[1]);
        target = new Vec3(b[0], 0, b[1]);
    }

    private Vec3 corner(double x, double y, double z) {
        double dx = x - source.x, dz = z - source.z;
        return switch (rotation) {
            case CLOCKWISE_90 -> target.add(-dz, y, dx);
            case CLOCKWISE_180 -> target.add(-dx, y, -dz);
            case COUNTERCLOCKWISE_90 -> target.add(dz, y, -dx);
            default -> new Vec3(x, y, z);
        };
    }

    Vec3 pivot(Vec3 local) {
        return corner(local.x + .5, local.y, local.z + .5).subtract(.5, 0, .5);
    }

    BlockPos cell(BlockPos local) {
        return BlockPos.containing(corner(local.getX() + .5, local.getY(), local.getZ() + .5));
    }

    AABB box(AABB b) {
        // Opposite corners remain opposite under a signed permutation of the axes.
        return new AABB(corner(b.minX,b.minY,b.minZ), corner(b.maxX,b.maxY,b.maxZ));
    }

    private String face(String key) {
        Direction d = Direction.byName(key.toLowerCase(Locale.ROOT));
        if (d == null || d.getAxis().isVertical()) return key;
        String name = rotation.rotate(d).getSerializedName();
        return key.equals(key.toUpperCase(Locale.ROOT)) ? name.toUpperCase(Locale.ROOT) : name;
    }

    // Only rotate connection metadata. Never descend into inventory or chambered item tags.
    void rotateNbt(CompoundTag tag) {
        if (rotation == Rotation.NONE) return;
        for (String key : List.of("Facing", "Direction", "facing", "direction", "CurrentFacing")) {
            if (tag.contains(key, Tag.TAG_STRING)) tag.putString(key, face(tag.getString(key)));
        }
        for (String key : List.of("Connections", "Connected", "Welds", "LayerConnections")) {
            if (tag.get(key) instanceof ListTag dirs && dirs.getElementType() == Tag.TAG_STRING) {
                for (int i = 0; i < dirs.size(); i++)
                    dirs.set(i, StringTag.valueOf(face(dirs.getString(i))));
            } else if (tag.get(key) instanceof CompoundTag faces) {
                CompoundTag turned = new CompoundTag();
                for (String k : faces.getAllKeys()) turned.put(face(k), faces.get(k));
                tag.put(key, turned);
            }
        }
        if (tag.get("CannonBehavior") instanceof CompoundTag behavior) rotateNbt(behavior);
    }
}
