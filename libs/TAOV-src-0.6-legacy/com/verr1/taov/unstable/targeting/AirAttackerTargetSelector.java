package com.verr1.taov.unstable.targeting;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.api.IAirContext;
import java.util.Comparator;
import java.util.List;
import kotlin.Pair;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.Ship;

public class AirAttackerTargetSelector extends AirBaseTargetSelector {
   private long cachedGroundTarget = -1L;

   public AirAttackerTargetSelector(IAirContext self) {
      super(self);
   }

   public static double computeVolume(AABBic aabBic) {
      return (double)((aabBic.maxX() - aabBic.minX()) * (aabBic.maxY() - aabBic.minY()) * (aabBic.maxZ() - aabBic.minZ()));
   }

   @Override
   public void updateAir() {
      super.updateAir();
      this.cacheGroundTarget();
   }

   protected void cacheGroundTarget() {
      List<Pair<Long, Double>> db = this.ground()
         .stream()
         .filter(s -> !AIServer.MANAGER.isInPool(s))
         .map(s -> new Pair(s, this.getShipOf(s).<AABBic>map(Ship::getShipAABB).map(AirAttackerTargetSelector::computeVolume).orElse(0.0)))
         .toList();
      this.cachedGroundTarget = this.ground()
         .stream()
         .filter(s -> !AIServer.MANAGER.isInPool(s))
         .map(s -> new Pair(s, this.getShipOf(s).<AABBic>map(Ship::getShipAABB).map(AirAttackerTargetSelector::computeVolume).orElse(0.0)))
         .max(Comparator.comparingDouble(Pair::getSecond))
         .<Long>map(Pair::getFirst)
         .orElse(-1L);
   }

   public long findGroundTarget() {
      return this.cachedGroundTarget;
   }
}
