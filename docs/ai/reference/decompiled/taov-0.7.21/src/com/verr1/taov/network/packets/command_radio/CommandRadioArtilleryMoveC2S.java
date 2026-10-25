package com.verr1.taov.network.packets.command_radio;

import com.verr1.taov.blocks.command_radio.CommandRadioBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record CommandRadioArtilleryMoveC2S(BlockPos pos, long allyId, BlockPos pixel) {
   public static void encode(CommandRadioArtilleryMoveC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.allyId);
      buf.m_130064_(m.pixel);
   }

   public static CommandRadioArtilleryMoveC2S decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      long allyId = buf.readLong();
      BlockPos pixel = buf.m_130135_();
      return new CommandRadioArtilleryMoveC2S(pos, allyId, pixel);
   }

   public static void handle(CommandRadioArtilleryMoveC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof CommandRadioBlockEntity radio) {
               radio.setArtilleryMove(m.allyId, m.pixel);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
