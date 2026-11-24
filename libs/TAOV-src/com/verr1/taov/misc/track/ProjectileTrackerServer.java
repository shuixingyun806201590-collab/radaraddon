package com.verr1.taov.misc.track;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.ProjectileTrackUpdatePacket;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

public class ProjectileTrackerServer {
   public static final Map<UUID, ProjectileTrackerServer> PLAYER_TRACKERS = new HashMap<>();
   private double accumulated = 0.0;
   private final UUID player;
   private long lastSendTime = System.currentTimeMillis();

   public static ProjectileTrackerServer getTracker(UUID playerUUID) {
      return PLAYER_TRACKERS.computeIfAbsent(playerUUID, ProjectileTrackerServer::new);
   }

   public ProjectileTrackerServer(UUID player) {
      this.player = player;
   }

   public void update(double newDamage, long timeStamp) {
      this.accumulated += newDamage;
      if ((double)(timeStamp - this.lastSendTime) > 500.0 && this.accumulated > 1000.0) {
         this.sendPacket();
         this.accumulated = 0.0;
         this.lastSendTime = timeStamp;
      }
   }

   public void sendPacket() {
      ServerPlayer p = ControlCraftServer.INSTANCE.m_6846_().m_11259_(this.player);
      if (p != null) {
         TaovNetworks.sendToPlayer(new ProjectileTrackUpdatePacket(this.accumulated), p);
      }
   }
}
