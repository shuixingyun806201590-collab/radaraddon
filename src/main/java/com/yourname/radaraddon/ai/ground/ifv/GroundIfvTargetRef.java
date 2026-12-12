package com.yourname.radaraddon.ai.ground.ifv;

import java.util.UUID;

/** Explicit player-AI identity supplied by an integration. Exactly one of shipId or entityUuid is set.
 * key is stable inside its provider; owner is the real player's UUID, never an NPC/fake-player UUID.
 * Coordinates and allegiance are deliberately absent: the receiver resolves the live world state itself.
 */
public record GroundIfvTargetRef(String key, UUID owner, long shipId, UUID entityUuid) {
    public static GroundIfvTargetRef ship(String key, UUID owner, long shipId) {
        return new GroundIfvTargetRef(key, owner, shipId, null);
    }

    public static GroundIfvTargetRef entity(String key, UUID owner, UUID entityUuid) {
        return new GroundIfvTargetRef(key, owner, 0L, entityUuid);
    }
}
