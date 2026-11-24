package com.verr1.taov.network.packets.client_display;

import com.verr1.taov.foundation.client.info_display.info_getter.NetInfoGetter;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public record DisplayInfoSync(BlockPos pos, float f) {
   public static void encode(DisplayInfoSync m, FriendlyByteBuf buf) {
      buf.m_130064_(m.pos);
      buf.writeFloat(m.f);
   }

   public static DisplayInfoSync decode(FriendlyByteBuf buf) {
      return new DisplayInfoSync(buf.m_130135_(), buf.readFloat());
   }

   public static void handle(DisplayInfoSync m, Supplier<Context> ctx) {
      Context c = ctx.get();
      c.enqueueWork(() -> NetInfoGetter.receive(m.pos, m.f));
      c.setPacketHandled(true);
   }
}
