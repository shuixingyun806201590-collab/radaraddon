package com.verr1.taov.network.packets.vault_claimer;

import com.verr1.taov.blocks.vault_claimer.VaultClaimerBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record VaultClaimerExtractMoneyC2S(BlockPos pos, int count) {
   public static void encode(VaultClaimerExtractMoneyC2S msg, FriendlyByteBuf buf) {
      buf.m_130064_(msg.pos);
      buf.m_130130_(msg.count);
   }

   public static VaultClaimerExtractMoneyC2S decode(FriendlyByteBuf buf) {
      return new VaultClaimerExtractMoneyC2S(buf.m_130135_(), buf.m_130242_());
   }

   public static void handle(VaultClaimerExtractMoneyC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player == null) {
         ctx.setPacketHandled(true);
      } else {
         ctx.enqueueWork(() -> {
            if (msg.count > 0) {
               ServerLevel level = player.m_284548_();
               if (level.m_46749_(msg.pos)) {
                  if (!(player.m_20275_((double)msg.pos.m_123341_() + 0.5, (double)msg.pos.m_123342_() + 0.5, (double)msg.pos.m_123343_() + 0.5) > 4096.0)) {
                     if (level.m_7702_(msg.pos) instanceof VaultClaimerBlockEntity claimer) {
                        claimer.extractMoney(msg.count, player);
                     }
                  }
               }
            }
         });
         ctx.setPacketHandled(true);
      }
   }
}
