package com.verr1.taov.network.packets;

import com.verr1.taov.TaovClient;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public record ProjectileTrackUpdatePacket(double accumulated) {
   public static void encode(ProjectileTrackUpdatePacket m, FriendlyByteBuf buf) {
      buf.writeDouble(m.accumulated);
   }

   public static ProjectileTrackUpdatePacket decode(FriendlyByteBuf buf) {
      return new ProjectileTrackUpdatePacket(buf.readDouble());
   }

   public static void handle(ProjectileTrackUpdatePacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> TaovClient.PROJECTILE_TRACKER.receive(m.accumulated()));
      context.setPacketHandled(true);
   }
}
