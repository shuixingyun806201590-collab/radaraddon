package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** World-lifetime cleanup and a complete snapshot for newly tracking clients. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class WeaponEvents {
    private WeaponEvents() {}
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if(event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof AbstractContraptionEntity entity)
            ContraptionWeapons.track(entity,player);
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if(event.getLevel() instanceof Level level) ContraptionWeapons.unload(level);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {ContraptionWeapons.clear();}
}

