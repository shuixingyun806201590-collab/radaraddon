package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.phys.Vec3;

/** One validated launch, kept only on the server stack and recomputed immediately before release. */
public final class SoldierGrenadePlan {
    public final Vec3 from, velocity, landing, aim;
    public SoldierGrenadePlan(Vec3 from, Vec3 velocity, Vec3 landing, Vec3 aim) {
        this.from = from;
        this.velocity = velocity;
        this.landing = landing;
        this.aim = aim;
    }
}
