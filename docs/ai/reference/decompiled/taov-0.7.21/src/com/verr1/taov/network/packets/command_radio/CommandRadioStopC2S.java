package com.verr1.taov.network.packets.command_radio;

import com.verr1.taov.blocks.command_radio.CommandRadioBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record CommandRadioStopC2S(BlockPos pos, long allyId) {
   public static void encode(CommandRadioStopC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.allyId);
   }

   public static CommandRadioStopC2S decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      long allyId = buf.readLong();
      return new CommandRadioStopC2S(pos, allyId);
   }

   public static void handle(CommandRadioStopC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof CommandRadioBlockEntity radio) {
               radio.setAllyStop(m.allyId);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
