package com.verr1.taov.blocks.radar;

import com.verr1.taov.unstable.AIServer;
import java.util.List;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class ServerRadar extends AbstractRadar {
   protected final RadarBlockEntity delegate;
   private boolean changed = false;

   public ServerRadar(RadarBlockEntity delegate) {
      this.delegate = delegate;
   }

   @Override
   public void setAntennaPosition(BlockPos antennaPosition) {
      if (!this.antennaPosition.equals(antennaPosition)) {
         super.setAntennaPosition(antennaPosition);
         this.setChanged();
      }
   }

   @Override
   public void setMainPedalDirection(IAntennaViewProvider mainPedalDirection) {
      super.setMainPedalDirection(mainPedalDirection);
      this.setChanged();
   }

   @Override
   public void setMaxDistance(double maxDistance) {
      if (!(Math.abs(maxDistance - this.maxDistance) < 0.01)) {
         super.setMaxDistance(maxDistance);
         this.setChanged();
      }
   }

   @Override
   public void setMainPedalWidth(double mainPedalWidth) {
      if (!(Math.abs(mainPedalWidth - this.mainPedalWidth) < 0.01)) {
         super.setMainPedalWidth(mainPedalWidth);
         this.setChanged();
      }
   }

   public void setChanged() {
      this.changed = true;
   }

   public void unsetChanged() {
      this.changed = false;
   }

   public boolean changed() {
      return this.changed;
   }

   @Override
   protected Matrix4dc transform() {
      return this.delegate.readSelf().s2wTransform();
   }

   @Override
   protected Ship shipOf(long id) {
      return (Ship)AIServer.MANAGER.getShipOf(id).orElse(null);
   }

   @Override
   protected Vector3dc selfPositionShip() {
      return this.delegate.positionModel();
   }

   @Override
   protected boolean filter(RadarBlockEntity.Acquired acquired, Vector3dc antennaWorldView, Vector3dc antennaWorldPosition) {
      Vector3dc p = this.positionOf(acquired.id());
      Vector3dc rel = p.sub(antennaWorldPosition, new Vector3d());
      return rel.length() < this.maxDistance && rel.angle(antennaWorldView) < this.mainPedalWidth / 2.0;
   }

   @Override
   protected List<RadarBlockEntity.Acquired> acquireAll() {
      return AIServer.MANAGER.getAllShips().stream().map(RadarBlockEntity.Acquired::of).toList();
   }
}
