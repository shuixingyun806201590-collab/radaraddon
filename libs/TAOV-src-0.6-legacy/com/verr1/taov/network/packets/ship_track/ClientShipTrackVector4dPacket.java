package com.verr1.taov.network.packets.ship_track;

import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.unstable.AIServer;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;

public record ClientShipTrackVector4dPacket(long id, double x, double y, double z, double w, ClientShipTrackVector4dPacket.Field field) {
   public static void encode(ClientShipTrackVector4dPacket m, FriendlyByteBuf buf) {
      buf.writeLong(m.id);
      buf.writeDouble(m.x);
      buf.writeDouble(m.y);
      buf.writeDouble(m.z);
      buf.writeDouble(m.w);
      buf.m_130068_(m.field);
   }

   public static ClientShipTrackVector4dPacket decode(FriendlyByteBuf buf) {
      return new ClientShipTrackVector4dPacket(
         buf.readLong(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         buf.readDouble(),
         (ClientShipTrackVector4dPacket.Field)buf.m_130066_(ClientShipTrackVector4dPacket.Field.class)
      );
   }

   public static void handle(ClientShipTrackVector4dPacket m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         ClientShipTrackVector4dPacket.Field f = m.field;
         if (f == ClientShipTrackVector4dPacket.Field.INVALID) {
            ClientShipTracker.remove(m.id());
         } else {
            f.apply(new Double[]{m.x, m.y, m.z, m.w}, ClientShipTracker.computeIfAbsent(m.id));
         }
      });
      context.setPacketHandled(true);
   }

   public static enum Field {
      VELOCITY(s -> toArray(s.getVelocity()), (vs, ct) -> ct.velocity().receive(new Vector3d(vs[0], vs[1], vs[2]))),
      POSITION(s -> toArray(s.getTransform().getPositionInWorld()), (vs, ct) -> ct.position().receive(new Vector3d(vs[0], vs[1], vs[2]))),
      ANGULAR_VELOCITY(s -> toArray(s.getOmega()), (vs, ct) -> ct.angularVelocity().receive(new Vector3d(vs[0], vs[1], vs[2]))),
      QUATERNION(s -> toArray(s.getTransform().getShipToWorldRotation()), (vs, ct) -> ct.rotation().receive(new Quaterniond(vs[0], vs[1], vs[2], vs[3]))),
      IS_AI(s -> {
         boolean isAI = AIServer.MANAGER.isAI(s.getId());
         return new Double[]{isAI ? 1.0 : 0.0, 0.0, 0.0, 0.0};
      }, (vs, ct) -> ct.isAI().receive(Boolean.valueOf(vs[0] > 0.5))),
      INVALID(s -> new Double[]{0.0, 0.0, 0.0, 0.0}, ($, $$) -> {
      });

      final Function<ServerShip, Double[]> fetcher;
      final BiConsumer<Double[], ClientShipTracker> applier;

      private Field(Function<ServerShip, Double[]> fetcher, BiConsumer<Double[], ClientShipTracker> applier) {
         this.fetcher = fetcher;
         this.applier = applier;
      }

      public Double[] fetch(ServerShip ship) {
         return this.fetcher.apply(ship);
      }

      public void apply(Double[] values, ClientShipTracker tracker) {
         this.applier.accept(values, tracker);
      }

      static Double[] toArray(Vector3dc v) {
         return new Double[]{v.x(), v.y(), v.z(), 0.0};
      }

      static Double[] toArray(Quaterniondc v) {
         return new Double[]{v.x(), v.y(), v.z(), v.w()};
      }
   }
}
