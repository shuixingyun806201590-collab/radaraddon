package com.yourname.radaraddon.campaign;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/** One finite footprint; owned only by the server thread. */
final class CampaignConstructionBatch {
    final ServerLevel level;
    final UUID owner;
    final Set<Long> chunks = new LinkedHashSet<>();
    final java.util.Map<UUID, Set<Long>> claims = new java.util.HashMap<>();
    final java.util.Map<UUID, Long> renewals = new java.util.HashMap<>();
    boolean city;
    long expires;
    CampaignConstructionBatch(ServerLevel level, UUID owner) { this.level = level; this.owner = owner; }
}
