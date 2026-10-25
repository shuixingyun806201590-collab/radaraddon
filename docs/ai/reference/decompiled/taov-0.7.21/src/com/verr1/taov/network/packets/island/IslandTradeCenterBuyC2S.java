package com.verr1.taov.network.packets.island;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.island_buildings.trade_center.TradeCenterBlockEntity;
import com.verr1.taov.foundation.data.islands.relation.FactionPreference;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record IslandTradeCenterBuyC2S(BlockPos pos, Map<Integer, Integer> cart, FactionPreference preference) {
   public static void encode(IslandTradeCenterBuyC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.INT, SerializeUtils.INT).serialize(m.cart));
      buf.m_130068_(m.preference);
   }

   public static IslandTradeCenterBuyC2S decode(FriendlyByteBuf buf) {
      return new IslandTradeCenterBuyC2S(
         buf.m_130135_(),
         (Map<Integer, Integer>)SerializeUtils.ofMap(SerializeUtils.INT, SerializeUtils.INT).deserialize(buf.m_130260_()),
         (FactionPreference)buf.m_130066_(FactionPreference.class)
      );
   }

   public static void handle(IslandTradeCenterBuyC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            if (sp.m_9236_().m_7702_(m.pos) instanceof TradeCenterBlockEntity sbe) {
               sbe.handleTrade(sp, m.cart, m.preference);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
