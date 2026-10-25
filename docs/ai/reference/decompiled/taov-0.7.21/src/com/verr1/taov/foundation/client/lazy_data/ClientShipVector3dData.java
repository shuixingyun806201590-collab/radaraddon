package com.verr1.taov.foundation.client.lazy_data;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackRequest;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackVector4dPacket;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class ClientShipVector3dData extends NetworkLazyData<Vector3dc> {
   private final ClientShipTrackVector4dPacket.Field field;
   private final long id;

   public ClientShipVector3dData(long id, long cooldownSeconds, ClientShipTrackVector4dPacket.Field field) {
      super(new Vector3d(), cooldownSeconds);
      this.field = field;
      this.id = id;
      this.fetch();
   }

   @Override
   public void sendPacket() {
      TaovNetworks.CHANNEL.sendToServer(new ClientShipTrackRequest(this.id, this.field));
   }
}
