package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The grenade's persisted side still protects its allies if its thrower died or unloaded before detonation. */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class SoldierGrenadeBlast {
    private SoldierGrenadeBlast() {}

    @SubscribeEvent
    public static void detonate(ExplosionEvent.Detonate event) {
        if (!(event.getExplosion().getDirectSourceEntity() instanceof SoldierGrenadeEntity grenade)) return;
        int side = grenade.sourceSide();
        if (side == SoldierSide.NONE) return;
        event.getAffectedEntities().removeIf(entity -> protectedFrom(side, entity));
    }

    static boolean protectedFrom(int side, Entity entity) {
        if (entity instanceof SoldierBody soldier) return soldier.side() == side;
        return side == SoldierSide.FRIENDLY && entity instanceof Player;
    }
}
