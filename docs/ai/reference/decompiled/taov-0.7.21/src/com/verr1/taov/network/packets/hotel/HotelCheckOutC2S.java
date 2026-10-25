package com.verr1.taov.network.packets.hotel;

import com.verr1.taov.blocks.hotel.HotelBlockEntity;
import com.verr1.taov.network.TaovNetworks;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record HotelCheckOutC2S(BlockPos hotelPos, int roomIndex, int crewIndex) {
   public static void encode(HotelCheckOutC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.hotelPos);
      buf.writeInt(m.roomIndex);
      buf.writeInt(m.crewIndex);
   }

   public static HotelCheckOutC2S decode(FriendlyByteBuf buf) {
      return new HotelCheckOutC2S(buf.m_130135_(), buf.readInt(), buf.readInt());
   }

   public static void handle(HotelCheckOutC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.hotelPos) instanceof HotelBlockEntity hbe) {
               if (m.roomIndex >= 0 && m.roomIndex < hbe.rooms.size()) {
                  hbe.checkOutCrewFromRoom(m.roomIndex, m.crewIndex);
                  TaovNetworks.openHotelTo(player, hbe.m_58899_(), hbe.rooms, hbe.getScreenTransfer());
               }
            }
         }
      });
      c.setPacketHandled(true);
   }
}
