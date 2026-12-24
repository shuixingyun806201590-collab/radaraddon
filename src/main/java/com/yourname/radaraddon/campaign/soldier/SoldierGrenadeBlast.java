package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** The planner protects nearby allies before release. Once thrown, exposure and damage apply to both sides. */
public final class SoldierGrenadeBlast {
    private SoldierGrenadeBlast() {}

    static void detonate(ServerLevel level, SoldierGrenadeEntity grenade, Entity owner) {
        level.explode(grenade, level.damageSources().explosion(grenade, owner), null,
                grenade.getX(), grenade.getY(), grenade.getZ(), SoldierGrenadeBallistics.POWER,
                false, Level.ExplosionInteraction.NONE);
    }
}
