package com.yourname.radaraddon.deadlystrike;

import net.minecraft.world.entity.LivingEntity;

/** Source supplied by an existing blast/logical-round executor for one exact hurt invocation. */
public final class DsExplicitHurt {
    public final LivingEntity victim;
    public final long shot;
    public boolean claimed;
    public DsExplicitHurt(LivingEntity victim, long shot) { this.victim = victim; this.shot = shot; }
}
