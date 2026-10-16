package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * FX-02: what a projectile looked like the moment it touched something, before any parent class rewrote its
 * velocity. {@code velocity} is the pre-impact world velocity (blocks/tick). {@code hit}, {@code face} and
 * {@code blockPos} share one frame: shipyard for a ship hit, world for terrain; any of them may be null (an
 * entity hit has no face, an unresolved ship face keeps only the velocity). Memory only, never saved.
 */
public record ImpactSnapshot(Vec3 velocity, Vec3 hit, Direction face, BlockPos blockPos, long tick) {
    /** A snapshot older than this many ticks belongs to some other event (a delayed or child blast). */
    public static final long MAX_AGE=2;

    public boolean freshAt(long now){
        return now>=tick&&now-tick<=MAX_AGE;
    }
}
