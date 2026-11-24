package com.verr1.taov.events.game_events;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public record GameEventListenerToken(ResourceKey<Level> dimension, BlockPos pos) {
   public GameEventListenerToken(ResourceKey<Level> dimension, BlockPos pos) {
      pos = pos == null ? BlockPos.f_121853_ : pos.m_7949_();
      this.dimension = dimension;
      this.pos = pos;
   }

   @Nullable
   public static GameEventListenerToken of(@Nullable Level level, @Nullable BlockPos pos) {
      return level != null && pos != null ? new GameEventListenerToken(level.m_46472_(), pos) : null;
   }
}
