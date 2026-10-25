package com.verr1.taov.network.packets.wharf;

import com.verr1.taov.blocks.wharf.WharfBlockEntity;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.index.TaovAdvancements;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record WharfSetHarborC2S(BlockPos pos, long shipId) {
   public static void encode(WharfSetHarborC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.shipId);
   }

   public static WharfSetHarborC2S decode(FriendlyByteBuf buf) {
      return new WharfSetHarborC2S(buf.m_130135_(), buf.readLong());
   }

   public static void handle(WharfSetHarborC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (ownsShip(player, m.shipId)) {
               if (player.m_284548_().m_7702_(m.pos) instanceof WharfBlockEntity wharf) {
                  TaovAdvancements.SET_HOME.award(player);
                  wharf.setShipHarbor(m.shipId);
                  wharf.openScreen(player);
               }
            }
         }
      });
      c.setPacketHandled(true);
   }

   static boolean ownsShip(ServerPlayer player, long shipId) {
      TaovTeamShipsData data = TaovTeamShipsStorage.get(player.m_284548_()).get(shipId);
      return data != null && TaovTeamUtils.getPlayerDataKey(player).equals(data.teamId);
   }
}
