package com.verr1.taov.misc.track;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.mixin.accessor.ShipObjectServerWorldAccessor;
import com.verr1.taov.TaovMod;
import com.verr1.taov.unstable.AIServer;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ConstraintClusterUtil {
   public static Optional<Long> shipOf(long id) {
      return AIServer.MANAGER.getShipOf(id).map(Ship::getId);
   }

   public static String dimensionOf(long id) {
      return AIServer.MANAGER.dimensionOf(id);
   }

   private static ServerShipWorldCore vsWorld() {
      return Objects.requireNonNull(VSGameUtilsKt.getShipObjectWorld(ControlCraftServer.INSTANCE));
   }

   private static Optional<ShipObjectServerWorldAccessor> safeCast() {
      return Optional.ofNullable(vsWorld()).map(ShipObjectServerWorldAccessor.class::cast);
   }

   public static List<VSConstraint> constraintsOf(long id, Predicate<VSConstraint> filter) {
      return safeCast().map(accessor -> {
         Map<Integer, VSConstraint> constraints = accessor.controlCraft$getConstraints();
         Map<Long, Set<Integer>> shipIdToConstraints = accessor.controlCraft$getShipIdToConstraints();
         return Optional.ofNullable(shipIdToConstraints.get(id)).map(set -> set.stream().map(constraints::get).filter(filter).toList()).orElse(List.of());
      }).orElse(List.of());
   }

   public static List<Long> connectedOf(long id, Predicate<Long> filter) {
      return constraintsOf(id, constraint -> true).stream().map(constraint -> {
         long id_0 = constraint.getShipId0();
         long id_1 = constraint.getShipId1();
         return id == id_0 ? id_1 : id_0;
      }).filter(filter).distinct().toList();
   }

   @NotNull
   public static Set<Long> clusterOf(long id) {
      if (shipOf(id).isEmpty()) {
         return Set.of();
      } else {
         int max_depth = 1024;
         Long GROUND_BODY_ID = (Long)vsWorld().getDimensionToGroundBodyIdImmutable().get(dimensionOf(id));
         HashSet<Long> clusterSet = new HashSet<>();
         Queue<Long> unvisited = new ArrayDeque<>(List.of(id));

         while (!unvisited.isEmpty() && max_depth > 0) {
            long current = unvisited.poll();
            clusterSet.add(current);
            connectedOf(current, id_ -> !clusterSet.contains(id_) && !Objects.equals(id_, GROUND_BODY_ID)).forEach(unvisited::offer);
            if (max_depth-- == 1) {
               TaovMod.LOGGER.warn("Cluster search depth exceeded !");
            }
         }

         return clusterSet;
      }
   }
}
