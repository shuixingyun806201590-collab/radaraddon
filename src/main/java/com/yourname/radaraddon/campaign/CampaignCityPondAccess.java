package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPondDependencyAccess;
import com.yourname.radaraddon.dhground.DhGroundObjectServer;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Uses the same global FULL/non-ticking queue as remote city construction, under an independent pond owner. */
final class CampaignCityPondAccess implements CityPondDependencyAccess<ServerLevel> {
    @Override public boolean prepare(ServerLevel level, long chunk, UUID owner) {
        return DhGroundObjectServer.prepareChunk(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner);
    }
    @Override public void release(ServerLevel level, long chunk, UUID owner) {
        DhGroundObjectServer.releasePrepared(level, ChunkPos.getX(chunk), ChunkPos.getZ(chunk), owner);
    }
}
