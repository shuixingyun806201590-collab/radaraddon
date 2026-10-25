package com.verr1.taov.network.packets.npc.trade;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.entities.npcs.trade_npc.TradeNpc;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record TradeNPCBuyC2S(int entityId, Map<Integer, Integer> cart) {
   public static void encode(TradeNPCBuyC2S m, FriendlyByteBuf buf) {
      buf.writeInt(m.entityId);
      buf.m_130079_(SerializeUtils.ofMap(SerializeUtils.INT, SerializeUtils.INT).serialize(m.cart));
   }

   public static TradeNPCBuyC2S decode(FriendlyByteBuf buf) {
      return new TradeNPCBuyC2S(buf.readInt(), (Map<Integer, Integer>)SerializeUtils.ofMap(SerializeUtils.INT, SerializeUtils.INT).deserialize(buf.m_130260_()));
   }

   public static void handle(TradeNPCBuyC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer sp = c.getSender();
         if (sp != null) {
            ServerLevel level = sp.m_284548_();
            if (level.m_6815_(m.entityId) instanceof TradeNpc npc) {
               if (!npc.m_6084_()) {
                  return;
               }

               if (sp.m_20280_(npc) > 128.0) {
                  return;
               }

               npc.handleTrade(sp, m.cart);
            }
         }
      });
      c.setPacketHandled(true);
   }
}
