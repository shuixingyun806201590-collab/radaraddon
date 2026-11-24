package com.verr1.taov.network.packets.hotel;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.hotel.HotelScreen;
import com.verr1.taov.blocks.hotel.HotelScreenTransfer;
import com.verr1.taov.foundation.island.room.RoomUnit;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

public record HotelOpenS2C(BlockPos pos, List<RoomUnit> rooms, HotelScreenTransfer transfer) {
   public static void encode(HotelOpenS2C m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.m_130079_(SerializeUtils.ofList(RoomUnit.SER).serialize(m.rooms));
      buf.m_130079_(HotelScreenTransfer.SER.serialize(m.transfer));
   }

   public static HotelOpenS2C decode(FriendlyByteBuf buf) {
      return new HotelOpenS2C(
         buf.m_130135_(),
         (List<RoomUnit>)SerializeUtils.ofList(RoomUnit.SER).deserialize(buf.m_130260_()),
         (HotelScreenTransfer)HotelScreenTransfer.SER.deserialize(buf.m_130260_())
      );
   }

   public static void handle(HotelOpenS2C m, Supplier<Context> ctx) {
      Context c = ctx.get();
      if (c.getDirection().getReceptionSide().isClient()) {
         c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> HotelOpenS2C.Client.doOpenScreen(m)));
      }

      c.setPacketHandled(true);
   }

   @OnlyIn(Dist.CLIENT)
   private static final class Client {
      static void doOpenScreen(HotelOpenS2C m) {
         Minecraft mc = Minecraft.m_91087_();
         if (mc.f_91073_ != null) {
            if (mc.f_91080_ instanceof HotelScreen hotelScreen) {
               hotelScreen.refresh(m.rooms, m.transfer);
            } else {
               mc.m_91152_(new HotelScreen(m.pos, m.rooms, m.transfer));
            }
         }
      }
   }
}
