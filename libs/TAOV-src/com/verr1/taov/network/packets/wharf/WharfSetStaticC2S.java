package com.verr1.taov.network.packets.wharf;

import com.verr1.taov.blocks.wharf.WharfBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record WharfSetStaticC2S(BlockPos pos, long shipId, boolean toStatic) {
   public static void encode(WharfSetStaticC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeLong(m.shipId);
      buf.writeBoolean(m.toStatic);
   }

   public static WharfSetStaticC2S decode(FriendlyByteBuf buf) {
      return new WharfSetStaticC2S(buf.m_130135_(), buf.readLong(), buf.readBoolean());
   }

   public static void handle(WharfSetStaticC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (WharfSetHarborC2S.ownsShip(player, m.shipId)) {
               if (player.m_284548_().m_7702_(m.pos) instanceof WharfBlockEntity wharf) {
                  wharf.setShipStatic(m.shipId, m.toStatic);
                  wharf.openScreen(player);
               }
            }
         }
      });
      c.setPacketHandled(true);
   }
}
