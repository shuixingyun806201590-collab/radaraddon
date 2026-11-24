package com.verr1.taov.foundation.client.lazy_data;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackRequest;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackVector4dPacket;

public class ClientShipBooleanData extends NetworkLazyData<Boolean> {
   private final ClientShipTrackVector4dPacket.Field field;
   private final long id;

   public ClientShipBooleanData(long id, long cooldownSeconds, ClientShipTrackVector4dPacket.Field field) {
      super(false, cooldownSeconds);
      this.id = id;
      this.field = field;
      this.fetch();
   }

   @Override
   public void sendPacket() {
      TaovNetworks.CHANNEL.sendToServer(new ClientShipTrackRequest(this.id, this.field));
   }
}
