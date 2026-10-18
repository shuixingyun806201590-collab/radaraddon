package com.yourname.radaraddon.deadlystrike;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/** Exact synchronous hurt invocation; nested damage has its own source and cannot be borrowed. */
public final class DsHurtFrame {
    public final LivingEntity victim;
    public final ServerLevel level;
    public final Object epoch;
    public final long shot, tick;
    public final float before;
    public double nested;
    public boolean ambiguous, closed, nestedKilled;

    public DsHurtFrame(LivingEntity victim, ServerLevel level, Object epoch, long shot, long tick) {
        this.victim = victim; this.level = level; this.epoch = epoch;
        this.shot = shot; this.tick = tick; this.before = victim.getHealth();
    }
}
