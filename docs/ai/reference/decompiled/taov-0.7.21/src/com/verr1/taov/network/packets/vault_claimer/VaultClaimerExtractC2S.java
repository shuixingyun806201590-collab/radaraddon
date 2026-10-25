package com.verr1.taov.network.packets.vault_claimer;

import com.verr1.taov.blocks.vault_claimer.VaultClaimerBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record VaultClaimerExtractC2S(BlockPos pos, int action) {
   public static final int ACTION_ITEMS = 0;
   public static final int ACTION_EMERALD_CHEQUE = 1;
   public static final int ACTION_ORES = 2;
   public static final int ACTION_LOOT = 3;

   public static void encode(VaultClaimerExtractC2S msg, FriendlyByteBuf buf) {
      buf.m_130064_(msg.pos);
      buf.m_130130_(msg.action);
   }

   public static VaultClaimerExtractC2S decode(FriendlyByteBuf buf) {
      return new VaultClaimerExtractC2S(buf.m_130135_(), buf.m_130242_());
   }

   public static void handle(VaultClaimerExtractC2S msg, Supplier<Context> ctxSup) {
      Context ctx = ctxSup.get();
      ServerPlayer player = ctx.getSender();
      if (player == null) {
         ctx.setPacketHandled(true);
      } else {
         ctx.enqueueWork(() -> {
            ServerLevel level = player.m_284548_();
            if (level.m_46749_(msg.pos)) {
               if (!(player.m_20275_((double)msg.pos.m_123341_() + 0.5, (double)msg.pos.m_123342_() + 0.5, (double)msg.pos.m_123343_() + 0.5) > 4096.0)) {
                  if (level.m_7702_(msg.pos) instanceof VaultClaimerBlockEntity claimer) {
                     switch (msg.action) {
                        case 0:
                           claimer.extracItem();
                           break;
                        case 1:
                           claimer.extractEmeraldCheque();
                           break;
                        case 2:
                           claimer.extractOres();
                           break;
                        case 3:
                           claimer.extractLoot();
                     }
                  }
               }
            }
         });
         ctx.setPacketHandled(true);
      }
   }
}
