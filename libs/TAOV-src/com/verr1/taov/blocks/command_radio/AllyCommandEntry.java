package com.verr1.taov.blocks.command_radio;

import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

public record AllyCommandEntry(BlockPos pixel, AIVehicleUnit unit) {
   public static void encode(AllyCommandEntry e, FriendlyByteBuf buf) {
      buf.m_130064_(e.pixel);
      buf.m_130079_(AIVehicleUnit.SER.serialize(e.unit));
   }

   public static AllyCommandEntry decode(FriendlyByteBuf buf) {
      BlockPos pixel = buf.m_130135_();
      AIVehicleUnit unit = (AIVehicleUnit)AIVehicleUnit.SER.deserialize(buf.m_130260_());
      return new AllyCommandEntry(pixel, unit);
   }
}
