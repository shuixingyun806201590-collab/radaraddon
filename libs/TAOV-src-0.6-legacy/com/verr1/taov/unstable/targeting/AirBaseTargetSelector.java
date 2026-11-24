package com.verr1.taov.unstable.targeting;

import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.util.LazyTicker;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import kotlin.Pair;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class AirBaseTargetSelector {
   protected final Set<Long> inRange = new HashSet<>();
   protected final Set<Long> air = new HashSet<>();
   protected long currentTarget = -1L;
   protected static double maxRange = 600.0;
   protected final IAirContext self;
   protected final LazyTicker updater = new LazyTicker(60, this::updateInRange);
   protected final LazyTicker quickUpdater = new LazyTicker(10, this::updateAir);
   protected final LazyTicker constantUpdater = new LazyTicker(5, this::updateTarget);
   protected long cachedAirTarget = -1L;

   public AirBaseTargetSelector(IAirContext self) {
      this.self = self;
   }

   protected Optional<ServerShip> getShipOf(long id) {
      return AIServer.MANAGER.getShipOf(id);
   }

   public static Vector3d dropY(Vector3dc v) {
      return new Vector3d(v.x(), 0.0, v.z());
   }

   public void updateInRange() {
      this.inRange.clear();
      AIServer.MANAGER
         .getAllShips()
         .stream()
         .filter(s -> !AIServer.MANAGER.isInPool(s.getId()))
         .filter(s -> dropY(s.getTransform().getPositionInWorld()).distance(dropY(this.self.getPosition())) < maxRange)
         .filter(s -> s.getId() != this.self.shipId())
         .forEach(s -> this.inRange.add(s.getId()));
      this.updateAir();
   }

   public Set<Long> ground() {
      return this.inRange.stream().filter(s -> !this.air.contains(s)).collect(Collectors.toSet());
   }

   public void updateAir() {
      this.air.clear();
      this.inRange
         .stream()
         .map(s -> AIServer.MANAGER.getShipOf(s).orElse(null))
         .filter(Objects::nonNull)
         .map(s -> new Pair(s.getId(), s.getTransform().getPositionInWorld()))
         .filter(sp -> ((Vector3dc)sp.getSecond()).y() - this.getHeight((Vector3dc)sp.getSecond()) > 10.0)
         .forEach(sp -> this.air.add((Long)sp.getFirst()));
      this.cacheAirTarget();
   }

   public Vector3dc getVelocityOf(long id) {
      return AIServer.MANAGER.getShipOf(id).<Vector3dc>map(Ship::getVelocity).orElse(new Vector3d());
   }

   @Nullable
   public Vector3dc getPositionOf(long id) {
      return AIServer.MANAGER.getShipOf(id).map(s -> s.getTransform().getPositionInWorld()).orElse(null);
   }

   protected void cacheAirTarget() {
      this.cachedAirTarget = this.air
         .stream()
         .filter(s -> !AIServer.MANAGER.isInPool(s))
         .map(
            s -> new Pair(
                  s,
                  computeThreatScore(this.self.getPosition(), this.getPositionOf(s), this.self.getVelocity(), this.getVelocityOf(s), this.self.extremeRadius())
               )
         )
         .max(Comparator.comparingDouble(Pair::getSecond))
         .<Long>map(Pair::getFirst)
         .orElse(-1L);
   }

   public long findAirTarget() {
      return this.cachedAirTarget;
   }

   public void updateTarget() {
      this.currentTarget = this.findAirTarget();
   }

   public long getTarget() {
      return this.currentTarget;
   }

   public void tick() {
      this.updater.tick();
      this.quickUpdater.tick();
      this.constantUpdater.tick();
   }

   public static double computeThreatScore(
      Vector3dc selfPosition, Vector3dc targetPosition, Vector3dc selfVelocity, Vector3dc targetVelocity, double selfRadius
   ) {
      Vector3d relativePos = new Vector3d(targetPosition).sub(selfPosition);
      double distance = relativePos.length();
      if (distance > maxRange) {
         return 0.0;
      } else {
         if (distance < 1.0E-6) {
            distance = 1.0E-6;
         }

         Vector3d relativeVelocity = new Vector3d(targetVelocity).sub(selfVelocity);
         Vector3d unitRelativePos = new Vector3d(relativePos).normalize();
         double closingSpeed = -relativeVelocity.dot(unitRelativePos);
         if (closingSpeed <= 0.0) {
            return 0.0;
         } else {
            double targetSpeed = targetVelocity.length();
            if (targetSpeed < 1.0E-6) {
               return 0.0;
            } else {
               Vector3d unitTargetVelocity = new Vector3d(targetVelocity).normalize();
               Vector3d toSelf = new Vector3d(selfPosition).sub(targetPosition).normalize();
               double intentFactor = Math.max(0.0, unitTargetVelocity.dot(toSelf));
               return intentFactor < 0.5 ? 0.0 : closingSpeed * intentFactor / distance;
            }
         }
      }
   }

   private double getHeight(Vector3dc sp) {
      return (double)this.self.world().m_6924_(Types.WORLD_SURFACE, (int)sp.x(), (int)sp.z());
   }
}
