package com.verr1.taov.network.packets.debug;

import com.verr1.taov.TaovClient;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Vector3d;

public record DebugRenderLinePacket(double x0, double y0, double z0, double x1, double y1, double z1, double scale, int color, int token) {
   public static void encode(DebugRenderLinePacket m, FriendlyByteBuf buf) {
      buf.writeDouble(m.x0);
      buf.writeDouble(m.y0);
      buf.writeDouble(m.z0);
      buf.writeDouble(m.x1);
      buf.writeDouble(m.y1);
      buf.writeDouble(m.z1);
      buf.writeDouble(m.scale);
      buf.writeInt(m.color);
      buf.writeInt(m.token);
   }

   public static DebugRenderLinePacket decode(FriendlyByteBuf buf) {
      return new DebugRenderLinePacket(
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readInt(),
         buf.readInt()
      );
   }

   public static void handle(DebugRenderLinePacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> TaovClient.RENDERER.renderLine(new Vector3d(m.x0, m.y0, m.z0), new Vector3d(m.x1, m.y1, m.z1), m.scale, m.color, m.token));
      context.setPacketHandled(true);
   }
}
