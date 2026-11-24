package com.verr1.taov.network.packets.debug;

import com.verr1.taov.TaovClient;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;

public record DebugRenderBoxPacket(double x, double y, double z, double scale, double t, int color, int token) {
   public static void encode(DebugRenderBoxPacket m, FriendlyByteBuf buf) {
      buf.writeDouble(m.x);
      buf.writeDouble(m.y);
      buf.writeDouble(m.z);
      buf.writeDouble(m.scale);
      buf.writeDouble(m.t);
      buf.writeInt(m.color);
      buf.writeInt(m.token);
   }

   public static DebugRenderBoxPacket decode(FriendlyByteBuf buf) {
      return new DebugRenderBoxPacket(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readInt(), buf.readInt());
   }

   public static void handle(DebugRenderBoxPacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> TaovClient.RENDERER.renderBox(new Vector3d(m.x, m.y, m.z), m.scale, m.t, m.color, m.token));
      context.setPacketHandled(true);
   }
}
