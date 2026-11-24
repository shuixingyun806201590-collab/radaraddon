package com.verr1.taov.network.packets.hotel;

import com.verr1.taov.blocks.hotel.HotelBlockEntity;
import com.verr1.taov.network.TaovNetworks;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public record HotelScanAllC2S(BlockPos hotelPos) {
   public static void encode(HotelScanAllC2S m, FriendlyByteBuf buf) {
      buf.m_130064_(m.hotelPos);
   }

   public static HotelScanAllC2S decode(FriendlyByteBuf buf) {
      return new HotelScanAllC2S(buf.m_130135_());
   }

   public static void handle(HotelScanAllC2S m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> {
         ServerPlayer player = c.getSender();
         if (player != null) {
            if (player.m_284548_().m_7702_(m.hotelPos) instanceof HotelBlockEntity hbe) {
               hbe.scanAllRoomsForCrews();
               TaovNetworks.openHotelTo(player, hbe.m_58899_(), hbe.rooms, hbe.getScreenTransfer());
            }
         }
      });
      c.setPacketHandled(true);
   }
}
