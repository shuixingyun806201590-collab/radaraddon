package com.yourname.radaraddon.compat.controlcraft;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.network.PacketDistributor;

/**
 * ControlCraft 2.25.6 block-entity sync sends to every player on the server (PacketDistributor.ALL): field sync each
 * tick a key is queued plus every 100 ticks, NetworkHandler.syncForAllPlayers, and the camera / slider / propeller /
 * jet-rudder syncClient. spark NesnlCCoTj: 3.9% of the server thread, almost all of it per-connection sends.
 *
 * Every client handler drops the packet unless that client has the chunk loaded (isLoaded / getExistingBlockEntity),
 * so the players who can use it are exactly the chunk's trackers: ChunkMap.getPlayers, which VS extends with ship-chunk
 * watchers and ControlCraft with remote camera viewers. A client in another dimension could only mis-apply it to a
 * block entity at the same coordinates there. Off-thread calls (getChunkNow is null), unloaded chunks and anything
 * unexpected keep ControlCraft's own target. -Dradaraddon.ccSyncTracking=false turns it off. Top-level (tick path).
 */
public final class ControlCraftSyncTargets {
    private ControlCraftSyncTargets() {}

    static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("radaraddon.ccSyncTracking"));
    private static volatile boolean announced;

    /** The target for one ControlCraft sync of {@code be}: the chunk's trackers in place of ALL, else unchanged. */
    public static PacketDistributor.PacketTarget target(PacketDistributor<?> dist, Object be) {
        if (ENABLED && dist == PacketDistributor.ALL && be instanceof BlockEntity block
                && block.getLevel() instanceof ServerLevel level) {
            try {
                BlockPos p = block.getBlockPos();
                LevelChunk chunk = level.getChunkSource().getChunkNow(
                        SectionPos.blockToSectionCoord(p.getX()), SectionPos.blockToSectionCoord(p.getZ()));
                if (chunk != null) {
                    if (!announced) {
                        announced = true;
                        RadarAddonMod.LOGGER.info("[ControlCraftSync] block-entity sync goes to the chunk's trackers");
                    }
                    return PacketDistributor.TRACKING_CHUNK.with(() -> chunk);
                }
            } catch (RuntimeException ignored) {
                // fall through: ControlCraft's own broadcast
            }
        }
        return dist.noArg();
    }
}
