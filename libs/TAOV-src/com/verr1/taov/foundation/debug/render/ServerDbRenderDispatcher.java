package com.verr1.taov.foundation.debug.render;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.debug.DebugRenderBoxPacket;
import com.verr1.taov.network.packets.debug.DebugRenderLinePacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.joml.Vector3dc;

public class ServerDbRenderDispatcher implements IDbRenderer {
   private final List<UUID> infoTrackers = new ArrayList<>();

   public List<ServerPlayer> allTrackers() {
      PlayerList all = ServerLifecycleHooks.getCurrentServer().m_6846_();
      return this.infoTrackers.stream().<ServerPlayer>map(all::m_11259_).filter(Objects::nonNull).toList();
   }

   @Override
   public void renderBox(Vector3dc position, double scale, double t, int color, Object token) {
      this.sendToAllTracker(new DebugRenderBoxPacket(position.x(), position.y(), position.z(), scale, t, color, token.hashCode()));
   }

   protected <T> void sendToAllTracker(T message) {
      this.allTrackers().forEach(p -> TaovNetworks.sendToPlayer(message, p));
   }

   @Override
   public void renderLine(Vector3dc start, Vector3dc end, double scale, int color, Object token) {
      this.sendToAllTracker(new DebugRenderLinePacket(start.x(), start.y(), start.z(), end.x(), end.y(), end.z(), scale, color, token.hashCode()));
   }

   public void track(ServerPlayer player) {
      if (!this.infoTrackers.contains(player.m_20148_())) {
         this.infoTrackers.add(player.m_20148_());
      }
   }

   public void detrack(ServerPlayer player) {
      this.infoTrackers.remove(player.m_20148_());
   }
}
