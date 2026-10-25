package com.verr1.taov.blocks.command_radio;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record EnemyCommandEntry(BlockPos pixel, float heading) {
   public static void encode(EnemyCommandEntry e, FriendlyByteBuf buf) {
      buf.m_130064_(e.pixel);
      buf.writeFloat(e.heading);
   }

   public static EnemyCommandEntry decode(FriendlyByteBuf buf) {
      BlockPos pixel = buf.m_130135_();
      float heading = buf.readFloat();
      return new EnemyCommandEntry(pixel, heading);
   }
}
