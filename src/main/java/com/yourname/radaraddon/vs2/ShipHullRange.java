package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Where a VS ship's real blocks are, seen from a point outside it (MF-1, user 10-25 "ai的导弹总是提前引爆 导致伤害不了玩家载具"): AI
 * proximity fuzes measured to the ship's world AABB, which for a turned or banked hull is mostly air, so they burst well outside the
 * blocks and the warhead reached nothing. This looks along the line toward the hull's centre and returns the first collision voxel.
 * Top-level class, no nested types.
 */
public final class ShipHullRange {
    private ShipHullRange() {}

    /** First real block of the ship on the line p → hull centre, within reach blocks of p; null when none. */
    @Nullable
    public static Vec3 contactToward(ServerLevel l, long shipId, Vec3 p, double reach) {
        if (l == null || p == null || shipId == 0L || reach <= 0) return null;
        Object ship = VsPhysics.shipById(l, shipId);
        Vec3 c = ship == null ? null : VsPhysics.worldPos(ship);
        if (c == null) return null;
        Vec3 d = c.subtract(p);
        double len = d.length();
        if (len < 1.0e-6) return p;
        Vec3 to = len > reach ? p.add(d.scale(reach / len)) : c;
        ShipAimContact hit = ShipAimContact.raycast(l, shipId, p, to);
        return hit == null ? null : hit.worldLocation();
    }

    /** Blocks from p to the ship's real hull (looking toward its centre), or Double.MAX_VALUE when no block is within reach. */
    public static double toHull(ServerLevel l, long shipId, Vec3 p, double reach) {
        Vec3 hit = contactToward(l, shipId, p, reach);
        return hit == null ? Double.MAX_VALUE : p.distanceTo(hit);
    }
}
