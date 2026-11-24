package com.verr1.taov.network.packets.command_radio;

import com.verr1.taov.blocks.command_radio.CommandRadioBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record CommandRadioSetTargetC2S(BlockPos pos, long allyId, long targetId) {
   public static void encode(CommandRadioSetTargetC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.allyId);
      buf.writeLong(m.targetId);
   }

   public static CommandRadioSetTargetC2S decode(FriendlyByteBuf buf) {
      BlockPos pos = buf.m_130135_();
      long allyId = buf.readLong();
      long targetId = buf.readLong();
      return new CommandRadioSetTargetC2S(pos, allyId, targetId);
   }

   public static void handle(CommandRadioSetTargetC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof CommandRadioBlockEntity radio) {
               radio.setAllyManualTarget(m.allyId, m.targetId);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
