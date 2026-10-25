package com.verr1.taov.network.packets.island;

import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import com.verr1.taov.blocks.island_buildings.trade_center.IslandTradeCenterScreen;
import com.verr1.taov.blocks.island_buildings.trade_center.TradeCenterBlockEntity;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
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

public record TradeCenterOpenS2C(
   BlockPos pos,
   double reputation,
   List<HarborShopOffersV1> offers,
   List<Integer> index,
   WorldPeriodicalProperties worldProperties,
   FactionPreference factionPreference
) {
   public static void encode(TradeCenterOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeDouble(m.reputation);
      buf.m_236828_(m.offers, (b, o) -> b.m_130079_(HarborShopOffersV1.SER.serialize(o)));
      buf.m_236828_(m.index, FriendlyByteBuf::m_130130_);
      buf.m_130079_(WorldPeriodicalProperties.SER.serialize(m.worldProperties));
      buf.m_130068_(m.factionPreference);
   }

   public static TradeCenterOpenS2C decode(FriendlyByteBuf buf) {
      return new TradeCenterOpenS2C(
         buf.m_130135_(),
         buf.readDouble(),
         buf.m_236845_(b -> (HarborShopOffersV1)HarborShopOffersV1.SER.deserialize(Objects.requireNonNull(b.m_130260_()))),
         buf.m_236845_(FriendlyByteBuf::m_130242_),
         (WorldPeriodicalProperties)WorldPeriodicalProperties.SER.deserialize(Objects.requireNonNull(buf.m_130260_())),
         (FactionPreference)buf.m_130066_(FactionPreference.class)
      );
   }

   public static void handle(TradeCenterOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TradeCenterOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(TradeCenterOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         ClientLevel level = mc.f_91073_;
         if (level != null) {
            if (level.m_7702_(m.pos) instanceof TradeCenterBlockEntity sbe) {
               mc.m_91152_(new IslandTradeCenterScreen(sbe.m_58899_(), m.reputation, m.offers, m.index, m.worldProperties, m.factionPreference));
            }
         }
      }
   }
}
