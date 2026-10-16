package com.yourname.radaraddon.destruction;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/**
 * All positions here are world positions. A ship cell is carried separately by DamageCellRef.
 * {@code direction} keeps its old meaning (cone direction, jet line). {@code incident} (FX-02) is the unit world
 * direction the projectile was really travelling at impact, or null when unknown; the direct-hit core and the
 * OP-01 backface read it, never {@code direction}. {@code snapshot} says what the collision snapshot gave, for
 * the trace line: {@code face} (centre and incident), {@code vel} (incident only) or {@code none}.
 */
public record DestructionRequest(UUID id, UUID source, UUID owner, long seed, Vec3 center,
                                 Vec3 direction, WarheadDestructionProfile profile, Vec3 incident, String snapshot) {
    public DestructionRequest(UUID id, UUID source, UUID owner, long seed, Vec3 center,
                              Vec3 direction, WarheadDestructionProfile profile) {
        this(id, source, owner, seed, center, direction, profile, null, "none");
    }
    public DestructionRequest(UUID id, UUID source, UUID owner, long seed, Vec3 center,
                              Vec3 direction, WarheadDestructionProfile profile, Vec3 incident) {
        this(id, source, owner, seed, center, direction, profile, incident, "none");
    }
}
