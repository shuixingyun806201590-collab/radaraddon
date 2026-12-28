package com.yourname.radaraddon.logistics;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Common setup installs the logistics backend. All queries run on the server thread.
 * A registered provider returning null denies service, including the fallback exit. */
public interface SupplyBaseEndpoint {
    static void install(SupplyBaseEndpoint provider) {
        SupplyBaseBinding.provider = Objects.requireNonNull(provider);
    }

    static SupplyBaseEndpoint current() { return SupplyBaseBinding.provider; }

    UUID nearest(ServerLevel level, UUID owner, long shipId, Vec3 from);
    /** Live world position or null when the base is lost, inaccessible or deactivated. */
    Vec3 pad(ServerLevel level, UUID owner, UUID base);
    /** Validate and charge atomically on arrival, deduplicated by order. Missing rounds by registry ID. */
    boolean begin(ServerLevel level, UUID owner, UUID base, long shipId, UUID order,
                  Map<String, Integer> ammo, boolean repair);
    default boolean canCommand(ServerLevel level, UUID owner, long shipId) { return true; }
}

final class SupplyBaseBinding {
    static volatile SupplyBaseEndpoint provider;
}
