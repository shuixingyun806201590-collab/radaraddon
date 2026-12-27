package com.yourname.radaraddon.ai.ground.ifv;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** One immutable, server-validated target snapshot. Positions are world metres; velocity is metres/second.
 * Player UUIDs, hull ids and provider keys have separate key namespaces. Never use a player entity id as a hull id.
 * A snapshot is not permission to shoot: {@link GroundIfvTargets#refresh} must succeed again before firing.
 */
public record GroundIfvTarget(String key, UUID owner, long shipId, UUID entityUuid,
        String providerId, String providerKey, Vec3 position, Vec3 velocity, double radius, boolean armored) {
    public GroundIfvTarget(String key, UUID owner, long shipId, UUID entityUuid, String providerId,
            String providerKey, Vec3 position, Vec3 velocity, double radius) {
        this(key, owner, shipId, entityUuid, providerId, providerKey, position, velocity, radius, false);
    }

    public boolean npc() { return shipId == 0 && entityUuid != null && !entityUuid.equals(owner); }
    public boolean fromProvider() { return providerId != null && !providerId.isEmpty(); }
}
