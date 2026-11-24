package com.verr1.taov.network.packets.command_radio;

import com.verr1.taov.blocks.command_radio.CommandRadioBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record CommandRadioFollowC2S(BlockPos pos, long allyId, int slot) {
   public static void encode(CommandRadioFollowC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.allyId);
      buf.m_130130_(m.slot);
   }

   public static CommandRadioFollowC2S decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      long allyId = buf.readLong();
      int slot = buf.m_130242_();
      return new CommandRadioFollowC2S(pos, allyId, slot);
   }

   public static void handle(CommandRadioFollowC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof CommandRadioBlockEntity radio) {
               radio.setAllyFollow(m.allyId, m.slot);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
