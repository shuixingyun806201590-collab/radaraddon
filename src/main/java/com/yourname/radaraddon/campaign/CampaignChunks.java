package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * "Loaded right now" for the campaign's guard-then-read checks. Level.hasChunkAt only says the chunk has a FULL-level ticket: a chunk
 * still loading (a lease or a player ticket just added) passes it, and the getBlockState / getHeight after it then waits for the load
 * on the server thread (hitch 10-25: CampaignBases.place / openFacing / ground and CampaignBodies.countHull parked in
 * beforeAwaitChunk, 2.6 s ticks). getChunkNow never loads.
 */
public final class CampaignChunks {
    private CampaignChunks(){}
    public static boolean loaded(Level l,BlockPos p){return l.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null;}
}
