package com.yourname.radaraddon.fleet;

import net.minecraft.world.phys.Vec3;

/**
 * APU-6 tube muzzles from art/vikhr/mount_contract.json (tube_centers_blender, upper 2 / lower 4), facing north,
 * relative to the block centre like {@link FleetLaunchGeometry#offset}. Blender (y,z) maps to Minecraft
 * (x = y, y = z - .5); the tube mouths sit at Minecraft z = -1.5 (OBJ x = -1.5).
 */
public final class Apu6Geometry {
    private static final double[][] TUBES = {{-.36, .42}, {.36, .42}, {-.54, .02}, {-.18, .02}, {.18, .02}, {.54, .02}};
    private static final double MUZZLE_Z = -1.55;

    private Apu6Geometry() {}

    public static Vec3 muzzle(int cell) {
        double[] t = TUBES[Math.floorMod(cell, TUBES.length)];
        return new Vec3(t[0], t[1] - 1.0, MUZZLE_Z);
    }
}
