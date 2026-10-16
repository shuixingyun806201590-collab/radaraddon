package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * FX-02: what a projectile looked like the moment it touched something, before any parent class rewrote its
 * velocity. {@code velocity} is the pre-impact world velocity (blocks/tick). {@code hit}, {@code face} and
 * {@code blockPos} share one frame: shipyard for a ship hit, world for terrain. An entity hit has no face; an
 * unresolved ship face keeps only the velocity. {@code contactWorld} anchors runtime event ownership in the
 * collision-time world frame. Memory only, never saved.
 */
public record ImpactSnapshot(Vec3 velocity, Vec3 hit, Direction face, BlockPos blockPos, long tick, long collidedAt, Vec3 contactWorld) {
    /** Legacy/non-runtime callers have no frozen world-space event anchor. */
    public ImpactSnapshot(Vec3 velocity, Vec3 hit, Direction face, BlockPos blockPos, long tick, long collidedAt) {
        this(velocity, hit, face, blockPos, tick, collidedAt, null);
    }
    /** Snapshot taken the tick it is stored ({@code collidedAt == tick}). */
    public ImpactSnapshot(Vec3 velocity, Vec3 hit, Direction face, BlockPos blockPos, long tick) {
        this(velocity, hit, face, blockPos, tick, tick);
    }

    /** A snapshot older than this many ticks belongs to some other event (a delayed or child blast). */
    public static final long MAX_AGE=2;

    /** Ticks between the contact and the moment this snapshot was handed over (runtime event waits). */
    public long waited(){
        return Math.max(0,tick-collidedAt);
    }

    public boolean freshAt(long now){
        return now>=tick&&now-tick<=MAX_AGE;
    }
}
