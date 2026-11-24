package com.verr1.taov.network.packets.safe_harbor;

import com.verr1.taov.blocks.safe_harbor.SafeHarborBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record SafeHarborSetHarborC2S(BlockPos pos) {
   public static void encode(SafeHarborSetHarborC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
   }

   public static SafeHarborSetHarborC2S decode(FriendlyByteBuf buf) {
      return new SafeHarborSetHarborC2S(buf.m_130135_());
   }

   public static void handle(SafeHarborSetHarborC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.pos) instanceof SafeHarborBlockEntity be) {
               be.setSafeHarbor();
            }
         }
      });
      c.setPacketHandled(true);
   }
}
