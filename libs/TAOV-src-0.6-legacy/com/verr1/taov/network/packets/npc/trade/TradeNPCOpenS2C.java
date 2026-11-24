package com.verr1.taov.network.packets.npc.trade;

import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.entities.npcs.trade_npc.TradeNPCScreen;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record TradeNPCOpenS2C(int entityId, List<HarborShopOffersV1> offers, List<Integer> index) {
   public static void encode(TradeNPCOpenS2C m, FriendlyByteBuf buf) {
      buf.writeInt(m.entityId);
      buf.m_236828_(m.offers, (b, o) -> b.m_130079_(HarborShopOffersV1.SER.serialize(o)));
      buf.m_236828_(m.index, FriendlyByteBuf::m_130130_);
   }

   public static TradeNPCOpenS2C decode(FriendlyByteBuf buf) {
      return new TradeNPCOpenS2C(
         buf.readInt(),
         buf.m_236845_(b -> (HarborShopOffersV1)HarborShopOffersV1.SER.deserialize(Objects.requireNonNull(b.m_130260_()))),
         buf.m_236845_(FriendlyByteBuf::m_130242_)
      );
   }

   public static void handle(TradeNPCOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TradeNPCOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(TradeNPCOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            mc.m_91152_(new TradeNPCScreen(m.entityId, m.offers, m.index));
         }
      }
   }
}
