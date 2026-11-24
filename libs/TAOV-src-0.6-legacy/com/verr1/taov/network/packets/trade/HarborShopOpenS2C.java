package com.verr1.taov.network.packets.trade;

import com.verr1.taov.blocks.harbor_shop.HarborShopBlockEntityV1;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.blocks.harbor_shop.HarborShopScreen;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record HarborShopOpenS2C(BlockPos pos, double reputation, List<HarborShopOffersV1> offers, List<Integer> index) {
   public static void encode(HarborShopOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeDouble(m.reputation);
      buf.m_236828_(m.offers, (b, o) -> b.m_130079_(HarborShopOffersV1.SER.serialize(o)));
      buf.m_236828_(m.index, FriendlyByteBuf::m_130130_);
   }

   public static HarborShopOpenS2C decode(FriendlyByteBuf buf) {
      return new HarborShopOpenS2C(
         buf.m_130135_(),
         buf.readDouble(),
         buf.m_236845_(b -> (HarborShopOffersV1)HarborShopOffersV1.SER.deserialize(Objects.requireNonNull(b.m_130260_()))),
         buf.m_236845_(FriendlyByteBuf::m_130242_)
      );
   }

   public static void handle(HarborShopOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> HarborShopOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(HarborShopOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            if (level.m_7702_(m.pos) instanceof HarborShopBlockEntityV1 sbe) {
               mc.m_91152_(new HarborShopScreen(sbe.m_58899_(), m.reputation, m.offers, m.index));
            }
         }
      }
   }
}
