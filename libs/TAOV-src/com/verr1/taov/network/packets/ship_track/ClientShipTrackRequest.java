package com.verr1.taov.network.packets.ship_track;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.unstable.AIServer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;
import org.valkyrienskies.core.api.ships.ServerShip;

public record ClientShipTrackRequest(long id, ClientShipTrackVector4dPacket.Field field) {
   public static final Function<Long, ClientShipTrackVector4dPacket> REMOVE = id -> new ClientShipTrackVector4dPacket(
         id, 0.0, 0.0, 0.0, 0.0, ClientShipTrackVector4dPacket.Field.INVALID
      );

   public static void encode(ClientShipTrackRequest m, FriendlyByteBuf buf) {
      buf.writeLong(m.id);
      buf.m_130068_(m.field);
   }

   public static ClientShipTrackRequest decode(FriendlyByteBuf buf) {
      return new ClientShipTrackRequest(buf.readLong(), (ClientShipTrackVector4dPacket.Field)buf.m_130066_(ClientShipTrackVector4dPacket.Field.class));
   }

   public static void handle(ClientShipTrackRequest m, Supplier<Context> ctx) {
      Context context = ctx.get();
      context.enqueueWork(() -> {
         long id = m.id;
         ClientShipTrackVector4dPacket.Field field = m.field;
         ServerShip ship = AIServer.MANAGER.getShipOf(id).orElse(null);
         if (ship == null) {
            TaovNetworks.sendToPlayer(REMOVE.apply(id), context.getSender());
         } else {
            Double[] values = field.fetch(ship);
            TaovNetworks.sendToPlayer(new ClientShipTrackVector4dPacket(id, values[0], values[1], values[2], values[3], field), context.getSender());
         }
      });
      context.setPacketHandled(true);
   }
}
