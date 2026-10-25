package com.verr1.taov.network.packets.trade;

import com.verr1.taov.blocks.harbor_shop.HarborShopBlockEntityV1;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record HarborShopBuyC2S(BlockPos pos, int serverIndex) {
   public static void encode(HarborShopBuyC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130130_(m.serverIndex);
   }

   public static HarborShopBuyC2S decode(FriendlyByteBuf buf) {
      return new HarborShopBuyC2S(buf.m_130135_(), buf.m_130242_());
   }

   public static void handle(HarborShopBuyC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (sp.m_9236_().m_7702_(m.pos) instanceof HarborShopBlockEntityV1 sbe) {
               sbe.buy(sp, m.serverIndex);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
