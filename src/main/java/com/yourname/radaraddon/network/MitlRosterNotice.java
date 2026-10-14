package com.yourname.radaraddon.network;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Tells everyone who may hold a munition in their in-flight list (V / warhead view) that it is gone.
 * Rack and pod launches never set a projectile owner, and logical munitions end without a world-leave event,
 * so the owner check alone left dead missiles in the list and V flew the camera back to the blast point.
 */
public final class MitlRosterNotice {
    private MitlRosterNotice() {}

    public static void gone(ServerLevel level, UUID munition, @Nullable Entity entity, @Nullable UUID owner) {
        if (level == null || munition == null || level.getServer() == null) return;
        Set<UUID> to = new LinkedHashSet<>();
        if (owner != null) to.add(owner);
        if (entity instanceof Projectile p && p.getOwner() instanceof ServerPlayer sp) to.add(sp.getUUID());
        if (entity != null) {
            var context = com.yourname.radaraddon.eo.OpticalWeaponService.flightContext(entity);
            if (context != null && context.operator() != null) to.add(context.operator());
        }
        for (UUID id : to) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
            if (player != null) RadarAddonNetwork.sendToClient(player, new LaserPodMunitionSpawnPacket(-1, munition));
        }
    }
}
