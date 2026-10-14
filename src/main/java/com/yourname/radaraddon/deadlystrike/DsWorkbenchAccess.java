package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.server.level.ServerPlayer;

/** Rechecked on every mutation; physical proximity never grants edit rights. */
public final class DsWorkbenchAccess {
    private DsWorkbenchAccess() {}
    public static boolean allowed(ServerPlayer player, long shipId) {
        if (player == null || shipId <= 0) return false;
        if (player.hasPermissions(2)) return true;
        ShipYardSavedData data = ShipYardSavedData.get(player.getServer());
        java.util.UUID owner = data.worldClaims.get(shipId);
        return owner != null && data.canAccessVaultOwner(player.getUUID(), owner);
    }
}
