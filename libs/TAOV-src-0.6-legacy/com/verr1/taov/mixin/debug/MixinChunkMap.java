package com.verr1.taov.mixin.debug;

import com.verr1.taov.mixinduck.IChunkMapDuck;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin({ChunkMap.class})
public class MixinChunkMap implements IChunkMapDuck {
   @Shadow
   private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> f_140130_;

   @Override
   public Long2ObjectLinkedOpenHashMap<ChunkHolder> taovmod$getChunkHoldersMap() {
      return this.f_140130_;
   }
}
