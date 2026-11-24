package com.verr1.taov.foundation.client.lazy_data;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackRequest;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackVector4dPacket;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;

public class ClientShipVector4dData extends NetworkLazyData<Quaterniondc> {
   private final ClientShipTrackVector4dPacket.Field field;
   private final long id;

   public ClientShipVector4dData(long id, long cooldownSeconds, ClientShipTrackVector4dPacket.Field field) {
      super(new Quaterniond(), cooldownSeconds);
      this.field = field;
      this.id = id;
      this.fetch();
   }

   @Override
   public void sendPacket() {
      TaovNetworks.CHANNEL.sendToServer(new ClientShipTrackRequest(this.id, this.field));
   }
}
