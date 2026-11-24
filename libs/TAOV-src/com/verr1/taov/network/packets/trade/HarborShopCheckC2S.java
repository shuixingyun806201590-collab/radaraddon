package com.verr1.taov.network.packets.trade;

import com.verr1.taov.blocks.harbor_shop.HarborShopBlockEntityV1;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record HarborShopCheckC2S(BlockPos pos, HarborShopOffersV1 offer) {
   public static void encode(HarborShopCheckC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(HarborShopOffersV1.SER.serialize(m.offer));
   }

   public static HarborShopCheckC2S decode(FriendlyByteBuf buf) {
      return new HarborShopCheckC2S(buf.m_130135_(), (HarborShopOffersV1)HarborShopOffersV1.SER.deserialize(buf.m_130260_()));
   }

   public static void handle(HarborShopCheckC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (sp.m_9236_().m_7702_(m.pos) instanceof HarborShopBlockEntityV1 sbe) {
               sbe.checkLegality(m.offer, sp);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
