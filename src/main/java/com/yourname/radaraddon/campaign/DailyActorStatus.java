package com.yourname.radaraddon.campaign;

import net.minecraft.world.phys.Vec3;

/** World coordinates and remaining health fraction, suitable for a mission ledger. */
public record DailyActorStatus(Vec3 pos, long shipId, float hp, String state) {
    public DailyActorStatus {
        hp = "DESTROYED".equals(state) ? 0 : Math.max(0, Math.min(1, hp));
    }
}
