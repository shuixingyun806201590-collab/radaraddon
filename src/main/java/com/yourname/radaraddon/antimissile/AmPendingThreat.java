package com.yourname.radaraddon.antimissile;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * ECS hands its chosen threat to a launcher request on the server thread (as PendingPgBind does for ship aims): the
 * launcher API (FleetLauncherBlockEntity.request, contraption fire) has no target argument.
 */
public final class AmPendingThreat {
    private static final ThreadLocal<Entity> THREAT = new ThreadLocal<>();

    private AmPendingThreat() {}

    public static void begin(Entity threat) { THREAT.set(threat); }

    public static void end() { THREAT.remove(); }

    @Nullable
    public static Entity peek() { return THREAT.get(); }
}
