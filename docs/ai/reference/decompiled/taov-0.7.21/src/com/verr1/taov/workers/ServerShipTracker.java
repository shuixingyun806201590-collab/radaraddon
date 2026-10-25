package com.verr1.taov.workers;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ship_track.ClientShipTrackSyncPacket;
import com.verr1.taov.unstable.AIServer;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import org.valkyrienskies.core.api.ships.Ship;

public class ServerShipTracker {
   protected List<Long> fetchAllShips() {
      return AIServer.MANAGER.getAllShips().stream().<Long>map(Ship::getId).toList();
   }

   public void syncToPlayer(ServerPlayer player) {
      TaovNetworks.sendToPlayer(new ClientShipTrackSyncPacket(this.fetchAllShips()), player);
   }

   public void onPlayerJoin(ServerPlayer player) {
      this.syncToPlayer(player);
   }
}
