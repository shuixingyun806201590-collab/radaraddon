package com.yourname.radaraddon.grapple;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * GRP-1 a hook in flight as its cannon fired it (main thread, not saved): the cannon entity, the muzzle in the cannon
 * contraption's own frame (re-read every tick: the gun aims), the ship the cannon stands on (0 = ground), its pull level
 * (N), where it left the muzzle (world, for the miss range). Top-level record.
 */
public record GrappleShot(UUID cannon, Vec3 muzzleLocal, long cannonShip, double tmax, Vec3 launch) {}
