package com.verr1.taov.mixinduck;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;

public interface IChunkMapDuck {
   Long2ObjectLinkedOpenHashMap<ChunkHolder> taovmod$getChunkHoldersMap();
}
