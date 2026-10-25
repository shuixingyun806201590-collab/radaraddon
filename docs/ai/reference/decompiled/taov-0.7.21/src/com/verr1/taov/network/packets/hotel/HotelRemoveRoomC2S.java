package com.verr1.taov.network.packets.hotel;

import com.verr1.taov.blocks.hotel.HotelBlockEntity;
import com.verr1.taov.network.TaovNetworks;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record HotelRemoveRoomC2S(BlockPos hotelPos, int roomIndex) {
   public static void encode(HotelRemoveRoomC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.hotelPos);
      buf.writeInt(m.roomIndex);
   }

   public static HotelRemoveRoomC2S decode(FriendlyByteBuf buf) {
      return new HotelRemoveRoomC2S(buf.m_130135_(), buf.readInt());
   }

   public static void handle(HotelRemoveRoomC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.hotelPos) instanceof HotelBlockEntity hbe) {
               if (m.roomIndex >= 0 && m.roomIndex < hbe.rooms.size()) {
                  hbe.removeRoom(m.roomIndex);
                  TaovNetworks.openHotelTo(player, hbe.m_58899_(), hbe.rooms, hbe.getScreenTransfer());
               }
            }
         }
      });
      c.setPacketHandled(true);
   }
}
