package com.verr1.taov.experimental_quest.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public record QuestInstantiationContext(ServerLevel level, BlockPos anchorPos, int questLevel) {
   public QuestInstantiationContext(ServerLevel level, BlockPos anchorPos, int questLevel) {
      if (level == null) {
         throw new IllegalArgumentException("level must not be null");
      } else if (anchorPos == null) {
         throw new IllegalArgumentException("anchorPos must not be null");
      } else {
         this.level = level;
         this.anchorPos = anchorPos;
         this.questLevel = questLevel;
      }
   }
}
