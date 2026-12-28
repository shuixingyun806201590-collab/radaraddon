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
    /** A roster-owned fixed-wing aircraft or empty CH-53 completed its existing egress.
     * Null base denotes fuel expiry. The unit is unserviced; no automatic repair or inventory credit. */
    default void returned(ServerLevel level, UUID owner, UUID unit, UUID base, long shipId, String model,
                          Map<String,Integer> ammo, boolean repair) {}
    /** Explicit destruction while hull() still identifies this roster entry. A missing pilot is insufficient. */
    default void lost(ServerLevel level,UUID owner,UUID unit,long shipId,Vec3 at) {}

    /** Before logout / shutdown or a failed launch. Persist uncharged expenditure before acknowledging.
     * paidUntil > 0 means service was already paid through that absolute game tick. */
    default boolean suspended(ServerLevel level,UUID owner,UUID unit,long shipId,String model,
                              Map<String,Integer> ammo,boolean repair,long paidUntil) { return false; }

    /** Independent persistent roster proof. Never infer ownership from an in-memory flight lookup. */
    default boolean matchesFlight(ServerLevel level,UUID owner,UUID unit,long sortie,long shipId,String model){return false;}
    default boolean replacedHull(ServerLevel level,UUID owner,UUID unit,long sortie,long oldShip,long newShip,String model){return false;}

    default boolean canCommand(ServerLevel level, UUID owner, long shipId) { return true; }
}

final class SupplyBaseBinding {
    static volatile SupplyBaseEndpoint provider;
}
