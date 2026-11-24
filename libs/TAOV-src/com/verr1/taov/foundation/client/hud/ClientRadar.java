package com.verr1.taov.foundation.client.hud;

import com.verr1.taov.TaovClient;
import com.verr1.taov.blocks.radar.AbstractRadar;
import com.verr1.taov.blocks.radar.RadarBlockEntity;
import com.verr1.taov.foundation.client.ClientShipTracker;
import com.verr1.taov.workers.TimeCache;
import java.util.List;
import java.util.stream.Stream;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class ClientRadar extends AbstractRadar {
   private long trackedId = -1L;
   private Vector3dc selfPositionShip = new Vector3d();
   private long latestBeat = TimeCache.time();

   public boolean expired() {
      return TimeCache.time() - this.latestBeat > 3000L;
   }

   public long trackedId() {
      return this.trackedId;
   }

   public void setTrackedId(long trackedId) {
      this.trackedId = trackedId;
   }

   public void setSelfPositionShip(Vector3dc selfPositionShip) {
      this.selfPositionShip = selfPositionShip;
   }

   @Override
   protected Matrix4dc transform() {
      return this.shipOf(this.trackedId).getTransform().getShipToWorld();
   }

   public void receiveBeat() {
      this.latestBeat = TimeCache.time();
   }

   @Override
   protected Ship shipOf(long id) {
      return ClientShipTracker.computeIfAbsent(id);
   }

   @Override
   protected Vector3dc selfPositionShip() {
      return this.selfPositionShip;
   }

   @Override
   protected boolean filter(RadarBlockEntity.Acquired acquired, Vector3dc antennaWorldView, Vector3dc antennaWorldPosition) {
      Vector3dc p = this.positionOf(acquired.id());
      Vector3dc rel = p.sub(antennaWorldPosition, new Vector3d());
      return rel.length() < this.maxDistance && rel.angle(antennaWorldView) < this.mainPedalWidth / 2.0;
   }

   @Override
   protected List<RadarBlockEntity.Acquired> acquireAll() {
      Stream<Long> dominant = TaovClient.CLUSTER_PROXY
         .partition(ClientShipTracker.allShips().stream().map(ClientShipTracker::getId).toList())
         .stream()
         .flatMap(ls -> ls.stream().findFirst().stream());
      return dominant.map(ClientShipTracker::computeIfAbsent).map(RadarBlockEntity.Acquired::of).toList();
   }
}
