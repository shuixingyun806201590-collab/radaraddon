package com.verr1.taov.items.fuze;

import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.mixinduck.ITrackableEntityDuck;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Vector2f;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.fuzes.ProximityFuzeItem;

public class VSProximityFuzeItem extends ProximityFuzeItem {
   private static final int YAW_SAMPLE_COUNT = 12;
   private static final int PITCH_SAMPLE_COUNT = 12;
   private static final int RELATIVE_MOTION_SUBSTEPS = 8;
   private static final List<Vector3d> SAMPLE_DIRECTIONS = buildSampleDirections();

   public VSProximityFuzeItem(Properties properties) {
      super(properties);
   }

   public boolean onProjectileTick(ItemStack stack, AbstractCannonProjectile projectile) {
      super.onProjectileTick(stack, projectile);
      CompoundTag tag = stack.m_41784_();
      if (!tag.m_128471_("Armed")) {
         return false;
      } else {
         double detonationDistance = (double)Math.max(tag.m_128451_("DetonationDistance"), 1);
         Vec3 previous = new Vec3(projectile.f_19854_, projectile.f_19855_, projectile.f_19856_);
         Vec3 current = projectile.m_20182_();
         if (previous.m_82557_(current) < 1.0E-6) {
            return false;
         } else {
            Optional<Vec3> detonationPos = findShipDetonationPoint(projectile, previous, current, detonationDistance);
            detonationPos.ifPresent(projectile::m_146884_);
            return detonationPos.isPresent();
         }
      }
   }

   public boolean onProjectileClip(ItemStack stack, AbstractCannonProjectile projectile, Vec3 start, Vec3 end, ProjectileContext ctx, boolean baseFuze) {
      return false;
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      tooltip.add(Component.m_237115_("item.taov_core.vs_proximity_fuze.tooltip").m_130940_(ChatFormatting.GRAY));
   }

   private static Optional<Vec3> findShipDetonationPoint(AbstractCannonProjectile projectile, Vec3 startWorld, Vec3 endWorld, double detonationDistance) {
      Level level = projectile.m_9236_();
      AABB queryBox = new AABB(startWorld, endWorld).m_82400_(detonationDistance);
      Set<Long> ignoredShips = collectIgnoredShips(projectile);
      List<Vector3d> sampleDirections = getSampleDirections();
      Vec3 bestHit = null;
      double bestGlobalT = Double.POSITIVE_INFINITY;

      for (Ship ship : VSGameUtilsKt.getShipsIntersecting(level, queryBox)) {
         if (!ignoredShips.contains(ship.getId())) {
            AABBic baseShipBounds = ship.getShipAABB();
            if (baseShipBounds != null && baseShipBounds.isValid() && passesBroadPhase(ship, baseShipBounds, startWorld, endWorld, detonationDistance)) {
               AABBic inflatedShipBounds = inflateShipBounds(baseShipBounds, detonationDistance);
               if (inflatedShipBounds != null && inflatedShipBounds.isValid()) {
                  VSProximityFuzeItem.TimedSampleOrigin trigger = findFirstTriggerOnShip(
                     level, ship, inflatedShipBounds, startWorld, endWorld, detonationDistance, sampleDirections, bestGlobalT
                  );
                  if (trigger != null && trigger.globalT() < bestGlobalT) {
                     bestGlobalT = trigger.globalT();
                     bestHit = lerp(startWorld, endWorld, trigger.globalT());
                  }
               }
            }
         }
      }

      return Optional.ofNullable(bestHit);
   }

   private static boolean passesBroadPhase(Ship ship, AABBic shipBounds, Vec3 projectileStart, Vec3 projectileEnd, double detonationDistance) {
      double radius = getShipBoundsRadius(shipBounds, ship.getTransform());
      Vector3dc prevPos = ship.getPrevTickTransform().getPositionInWorld();
      Vector3dc currentPos = ship.getTransform().getPositionInWorld();
      AABB shipMotionAabb = new AABB(prevPos.x(), prevPos.y(), prevPos.z(), currentPos.x(), currentPos.y(), currentPos.z())
         .m_82400_(detonationDistance + radius);
      return segmentIntersectsAabb(shipMotionAabb, projectileStart, projectileEnd);
   }

   private static double getShipBoundsRadius(AABBic shipBounds, ShipTransform transform) {
      Vector3dc origin = transform.getPositionInShip();
      double maxDistanceSqr = 0.0;

      for (int x : new int[]{shipBounds.minX(), shipBounds.maxX()}) {
         for (int y : new int[]{shipBounds.minY(), shipBounds.maxY()}) {
            for (int z : new int[]{shipBounds.minZ(), shipBounds.maxZ()}) {
               double dx = (double)x - origin.x();
               double dy = (double)y - origin.y();
               double dz = (double)z - origin.z();
               maxDistanceSqr = Math.max(maxDistanceSqr, dx * dx + dy * dy + dz * dz);
            }
         }
      }

      Vector3dc scale = transform.getShipToWorldScaling();
      double maxScale = Math.max(Math.abs(scale.x()), Math.max(Math.abs(scale.y()), Math.abs(scale.z())));
      return Math.sqrt(maxDistanceSqr) * maxScale;
   }

   private static boolean segmentIntersectsAabb(AABB aabb, Vec3 start, Vec3 end) {
      return aabb.m_82390_(start) || aabb.m_82390_(end) || aabb.m_82371_(start, end).isPresent();
   }

   @Nullable
   private static VSProximityFuzeItem.TimedSampleOrigin findFirstTriggerOnShip(
      Level level,
      Ship ship,
      AABBic inflatedShipBounds,
      Vec3 projectileStart,
      Vec3 projectileEnd,
      double detonationDistance,
      List<Vector3d> sampleDirections,
      double maxGlobalT
   ) {
      for (int i = 0; i < 8; i++) {
         double segmentStartT = (double)i / 8.0;
         double segmentEndT = (double)(i + 1) / 8.0;
         VSProximityFuzeItem.TimedSegment clippedSegment = clipRelativeProjectileSegment(
            ship, inflatedShipBounds, projectileStart, projectileEnd, segmentStartT, segmentEndT
         );
         if (clippedSegment != null) {
            for (VSProximityFuzeItem.TimedSampleOrigin sampleOrigin : collectSampleOrigins(clippedSegment, detonationDistance)) {
               if (sampleOrigin.globalT() >= maxGlobalT) {
                  return null;
               }

               if (hasNearbyBlockHit(level, sampleOrigin.position(), detonationDistance, sampleDirections)) {
                  return sampleOrigin;
               }
            }
         }
      }

      return null;
   }

   @Nullable
   private static VSProximityFuzeItem.TimedSegment clipRelativeProjectileSegment(
      Ship ship, AABBic inflatedShipBounds, Vec3 projectileStart, Vec3 projectileEnd, double segmentStartT, double segmentEndT
   ) {
      Vec3 worldStart = lerp(projectileStart, projectileEnd, segmentStartT);
      Vec3 worldEnd = lerp(projectileStart, projectileEnd, segmentEndT);
      Vector3d shipStart = buildInterpolatedWorldToShip(ship, segmentStartT)
         .transformPosition(new Vector3d(worldStart.f_82479_, worldStart.f_82480_, worldStart.f_82481_));
      Vector3d shipEnd = buildInterpolatedWorldToShip(ship, segmentEndT)
         .transformPosition(new Vector3d(worldEnd.f_82479_, worldEnd.f_82480_, worldEnd.f_82481_));
      Vector2f interval = new Vector2f();
      int intersection = inflatedShipBounds.intersectLineSegment(
         (float)shipStart.x, (float)shipStart.y, (float)shipStart.z, (float)shipEnd.x, (float)shipEnd.y, (float)shipEnd.z, interval
      );
      boolean startInside = inflatedShipBounds.containsPoint((float)shipStart.x, (float)shipStart.y, (float)shipStart.z);
      boolean endInside = inflatedShipBounds.containsPoint((float)shipEnd.x, (float)shipEnd.y, (float)shipEnd.z);
      return intersection == -1 && !startInside && !endInside
         ? null
         : getClippedSegment(shipStart, shipEnd, interval, intersection, startInside, endInside, segmentStartT, segmentEndT);
   }

   private static Matrix4d buildInterpolatedWorldToShip(Ship ship, double t) {
      ShipTransform previous = ship.getPrevTickTransform();
      ShipTransform current = ship.getTransform();
      Vector3d position = new Vector3d(previous.getPositionInWorld()).lerp(current.getPositionInWorld(), t);
      Vector3dc positionInModel = current.getPositionInShip();
      return new Matrix4d()
         .translation(position)
         .rotate(current.getShipToWorldRotation())
         .scale(current.getShipToWorldScaling())
         .translate(-positionInModel.x(), -positionInModel.y(), -positionInModel.z())
         .invert();
   }

   @Nullable
   private static AABBic inflateShipBounds(@Nullable AABBic shipBounds, double detonationDistance) {
      if (shipBounds == null) {
         return null;
      } else {
         int inflate = Math.max(1, (int)Math.ceil(detonationDistance));
         return new AABBi(
            shipBounds.minX() - inflate,
            shipBounds.minY() - inflate,
            shipBounds.minZ() - inflate,
            shipBounds.maxX() + inflate,
            shipBounds.maxY() + inflate,
            shipBounds.maxZ() + inflate
         );
      }
   }

   private static boolean hasNearbyBlockHit(Level level, Vector3d sampleOriginShip, double detonationDistance, List<Vector3d> sampleDirections) {
      Vec3 originShip = new Vec3(sampleOriginShip.x, sampleOriginShip.y, sampleOriginShip.z);
      double maxDistanceSqr = detonationDistance * detonationDistance + 1.0E-6;

      for (Vector3d sampleDirection : sampleDirections) {
         Vector3d shipEnd = new Vector3d(sampleDirection).mul(detonationDistance).add(sampleOriginShip);
         BlockHitResult hit = RaycastUtilsKt.vanillaClip(
            level, new ClipContext(originShip, new Vec3(shipEnd.x, shipEnd.y, shipEnd.z), Block.COLLIDER, Fluid.NONE, (Entity)null)
         );
         if (hit.m_6662_() != Type.MISS) {
            double hitDistance = hit.m_82450_().m_82557_(originShip);
            if (hitDistance <= maxDistanceSqr) {
               return true;
            }
         }
      }

      return false;
   }

   @Nullable
   private static VSProximityFuzeItem.TimedSegment getClippedSegment(
      Vector3d start, Vector3d end, Vector2f interval, int intersection, boolean startInside, boolean endInside, double segmentStartT, double segmentEndT
   ) {
      if (intersection != 2 && intersection != 1) {
         if (intersection != 3 && (!startInside || !endInside)) {
            if (startInside) {
               return new VSProximityFuzeItem.TimedSegment(new Vector3d(start), new Vector3d(start), segmentStartT, segmentStartT);
            } else {
               return endInside ? new VSProximityFuzeItem.TimedSegment(new Vector3d(end), new Vector3d(end), segmentEndT, segmentEndT) : null;
            }
         } else {
            return new VSProximityFuzeItem.TimedSegment(new Vector3d(start), new Vector3d(end), segmentStartT, segmentEndT);
         }
      } else {
         double lambda0 = Math.max(0.0, (double)Math.min(interval.x, interval.y));
         double lambda1 = Math.min(1.0, (double)Math.max(interval.x, interval.y));
         if (intersection == 1) {
            if (startInside && !endInside) {
               lambda0 = 0.0;
            } else if (endInside && !startInside) {
               lambda1 = 1.0;
            }
         }

         Vector3d p0 = new Vector3d(start).lerp(end, lambda0);
         Vector3d p1 = new Vector3d(start).lerp(end, lambda1);
         return new VSProximityFuzeItem.TimedSegment(p0, p1, lerp(segmentStartT, segmentEndT, lambda0), lerp(segmentStartT, segmentEndT, lambda1));
      }
   }

   private static List<VSProximityFuzeItem.TimedSampleOrigin> collectSampleOrigins(VSProximityFuzeItem.TimedSegment clippedSegment, double detonationDistance) {
      Vector3d start = clippedSegment.start();
      Vector3d end = clippedSegment.end();
      double length = start.distance(end);
      List<VSProximityFuzeItem.TimedSampleOrigin> origins = new ArrayList<>();
      addSampleOrigin(origins, start, clippedSegment.startT());
      addSampleOrigin(origins, end, clippedSegment.endT());
      addSampleOrigin(origins, new Vector3d(start).lerp(end, 0.5), lerp(clippedSegment.startT(), clippedSegment.endT(), 0.5));
      if (length > 1.0E-6) {
         Vector3d direction = new Vector3d(end).sub(start).div(length);

         for (double distance = detonationDistance; distance < length - 1.0E-6; distance += detonationDistance) {
            double lambda = distance / length;
            addSampleOrigin(origins, new Vector3d(direction).mul(distance).add(start), lerp(clippedSegment.startT(), clippedSegment.endT(), lambda));
         }
      }

      origins.sort(Comparator.comparingDouble(VSProximityFuzeItem.TimedSampleOrigin::globalT));
      return origins;
   }

   private static void addSampleOrigin(List<VSProximityFuzeItem.TimedSampleOrigin> origins, Vector3d position, double globalT) {
      for (VSProximityFuzeItem.TimedSampleOrigin origin : origins) {
         if (origin.position().distanceSquared(position) < 1.0E-6) {
            return;
         }
      }

      origins.add(new VSProximityFuzeItem.TimedSampleOrigin(new Vector3d(position), globalT));
   }

   private static Vec3 lerp(Vec3 start, Vec3 end, double t) {
      return new Vec3(lerp(start.f_82479_, end.f_82479_, t), lerp(start.f_82480_, end.f_82480_, t), lerp(start.f_82481_, end.f_82481_, t));
   }

   private static double lerp(double start, double end, double t) {
      return start + (end - start) * t;
   }

   private static Set<Long> collectIgnoredShips(AbstractCannonProjectile projectile) {
      Set<Long> ignoredShips = new HashSet<>();
      CompoundTag persistentData = projectile.getPersistentData();
      if (!persistentData.m_128441_("source_ship_id")) {
         return ignoredShips;
      } else {
         long sourceShipId = persistentData.m_128454_("source_ship_id");
         ignoredShips.add(sourceShipId);
         if (projectile instanceof ITrackableEntityDuck trackable) {
            List<Long> cluster = trackable.taovmod$sources();
            if (cluster.isEmpty()) {
               cluster.addAll((Collection<? extends Long>)ProjectileTracker.CLUSTER_CACHE.getUnchecked(sourceShipId));
            }

            ignoredShips.addAll(cluster);
            return ignoredShips;
         } else {
            ignoredShips.addAll((Collection<? extends Long>)ProjectileTracker.CLUSTER_CACHE.getUnchecked(sourceShipId));
            return ignoredShips;
         }
      }
   }

   private static List<Vector3d> getSampleDirections() {
      return SAMPLE_DIRECTIONS;
   }

   private static List<Vector3d> buildSampleDirections() {
      List<Vector3d> directions = new ArrayList<>(144);

      for (int pitchIndex = 0; pitchIndex < 12; pitchIndex++) {
         double pitch = (-Math.PI / 2) + Math.PI * ((double)pitchIndex + 0.5) / 12.0;
         double cosPitch = Math.cos(pitch);
         double sinPitch = Math.sin(pitch);

         for (int yawIndex = 0; yawIndex < 12; yawIndex++) {
            double yaw = (Math.PI * 2) * (double)yawIndex / 12.0;
            directions.add(new Vector3d(Math.cos(yaw) * cosPitch, sinPitch, Math.sin(yaw) * cosPitch));
         }
      }

      return List.copyOf(directions);
   }

   private static record TimedSampleOrigin(Vector3d position, double globalT) {
   }

   private static record TimedSegment(Vector3d start, Vector3d end, double startT, double endT) {
   }
}
