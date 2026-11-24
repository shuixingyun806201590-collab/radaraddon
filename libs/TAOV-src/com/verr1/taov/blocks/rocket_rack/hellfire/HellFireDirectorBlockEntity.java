package com.verr1.taov.blocks.rocket_rack.hellfire;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovServer;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.events.game_events.HellFireScanEvent;
import com.verr1.taov.misc.track.ConstraintClusterUtil;
import com.verr1.taov.util.LatchBoolean;
import com.verr1.taov.util.TaovMathUtils;
import java.util.Optional;
import java.util.Random;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class HellFireDirectorBlockEntity extends TaovBlockEntityBase implements LockProvider {
   private static final double ACQUIRE_CONE_ANGLE = Math.toRadians(16.0);
   private static final double KEEP_CONE_ANGLE = Math.toRadians(24.0);
   private static final double MIN_TRACK_ANGLE = Math.toRadians(5.0);
   private static final int TRACK_GRACE_TICKS = 100;
   private static final double LOCK_DECAY_WHEN_LOST = 2.0;
   private static final double SCAN_THRESHOLD = 75.0;
   protected double clipRange = 800.0;
   protected double coneAngle = ACQUIRE_CONE_ANGLE;
   @Nullable
   private Ship closestTracked = null;
   private final Vector3d trackedPosition = new Vector3d();
   private double lockCount = 0.0;
   private double inaccurate = 40.0;
   private int graceTicks = 0;
   private final Vector3d noiseVec = new Vector3d(1.0, 0.0, 0.0);
   private final Random random = new Random();
   private final LatchBoolean alarmCooldown = new LatchBoolean(false, 20);

   public HellFireDirectorBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   @Override
   public Optional<Vector3dc> actualLock() {
      return Optional.ofNullable(this.closestTracked).map(s -> s.getTransform().getPositionInWorld());
   }

   @Override
   public Optional<Vector3dc> computeLock() {
      return this.closestTracked == null ? Optional.empty() : Optional.of(this.trackedPosition);
   }

   @Override
   public long lockedShip() {
      return Optional.ofNullable(this.closestTracked).<Long>map(Ship::getId).orElse(-1L);
   }

   @Override
   public Vector3dc lockVelocity() {
      return Optional.ofNullable(this.closestTracked).<Vector3dc>map(Ship::getVelocity).orElse(new Vector3d());
   }

   private boolean hasVisibilityToShip(Vec3 from, Vector3dc center, AABBdc shipBB) {
      double distToCenter = Math.sqrt(center.distanceSquared(ValkyrienSkies.toJOML(from)));
      double inflation = 3.0 + distToCenter * 0.18;
      AABB inflated = ValkyrienSkies.toMinecraft(new AABBd(shipBB)).m_82400_(inflation);
      return inflated.m_82371_(from, ValkyrienSkies.toMinecraft(center)).isPresent();
   }

   @Nullable
   private Ship pickTrackCandidate(Vec3 from, Vector3dc front, Level level, Predicate<Ship> filter) {
      Iterable<LoadedShip> ships = VSGameUtilsKt.getShipObjectWorld(level).getLoadedShips();
      Ship best = null;
      double bestScore = Double.MAX_VALUE;

      for (LoadedShip candidate : ships) {
         if (filter.test(candidate)) {
            AABBdc shipBB = candidate.getWorldAABB();
            Vector3dc center = shipBB.center(new Vector3d());
            Vector3d toCenter = center.sub(ValkyrienSkies.toJOML(from), new Vector3d());
            double distToCenter = toCenter.length();
            if (!(distToCenter > this.clipRange + 100.0) && !(distToCenter < 0.001)) {
               boolean keepingCurrent = candidate == this.closestTracked;
               if (keepingCurrent || canSwitchToTrack(candidate, this.closestTracked)) {
                  double allowedAngle = keepingCurrent ? KEEP_CONE_ANGLE : this.coneAngle;
                  double angle = toCenter.angle(front);
                  if (!(angle > allowedAngle)) {
                     boolean visible = this.hasVisibilityToShip(from, center, shipBB);
                     double score = angle / allowedAngle;
                     score += distToCenter / this.clipRange * 0.25;
                     if (!visible) {
                        score += 0.35;
                     }

                     if (score < bestScore) {
                        bestScore = score;
                        best = candidate;
                     }
                  }
               }
            }
         }
      }

      return best;
   }

   public static boolean canSwitchToTrack(@Nullable Ship newTrack, @Nullable Ship oldTrack) {
      if (oldTrack != null && newTrack != null) {
         boolean same = ConstraintClusterUtil.clusterOf(oldTrack.getId()).contains(newTrack.getId());
         boolean bigger = hasBiggerAABB(newTrack, oldTrack);
         return !same || bigger;
      } else {
         return true;
      }
   }

   public static boolean hasBiggerAABB(@NotNull Ship a, @NotNull Ship b) {
      return Optional.ofNullable(a.getShipAABB()).map(TaovMathUtils::volume).orElse(0.0)
         > Optional.ofNullable(b.getShipAABB()).map(TaovMathUtils::volume).orElse(0.0);
   }

   public void updateClosest() {
      Vector3dc v = this.front();
      Vector3dc p = this.position();
      Vec3 from = ValkyrienSkies.toMinecraft(p);
      Ship s = this.pickTrackCandidate(from, v, this.f_58857_, ship -> ship.getId() != this.getShipOrGroundID());
      if (s != null) {
         if (s == this.closestTracked) {
            this.graceTicks = 100;
         } else {
            this.closestTracked = s;
            this.lockCount = Math.min(this.lockCount, 25.0);
            this.graceTicks = 100;
         }
      } else if (this.graceTicks > 0) {
         this.graceTicks--;
      } else {
         this.closestTracked = null;
      }
   }

   @Override
   public float coneRate() {
      return (float)(this.lockCount / 100.0);
   }

   @Override
   public double inaccurate() {
      return this.inaccurate;
   }

   public void updateTrack() {
      if (this.closestTracked == null) {
         this.lockCount = MathUtils.clamp(this.lockCount - 2.0, 0.0, 100.0);
         this.inaccurate = Math.pow(Math.abs(1.0 - this.lockCount / 100.0), 1.5) * 40.0;
      } else {
         Vector3dc v = this.front();
         Vector3dc p = this.position();
         Vector3dc pt = this.closestTracked.getTransform().getPositionInWorld();
         Vector3d dir = pt.sub(p, new Vector3d());
         double dist = dir.length();
         double distFactor = MathUtils.clamp(120.0 / (dist + 120.0), 0.0, 1.0);
         double allowedAngle = Math.max(MIN_TRACK_ANGLE, MIN_TRACK_ANGLE + (this.coneAngle - MIN_TRACK_ANGLE) * distFactor);
         double angle = dir.angle(v);
         double normalizedAngle = angle / allowedAngle;
         double r;
         if (normalizedAngle <= 1.0) {
            double centered = 1.0 - MathUtils.clamp(normalizedAngle, 0.0, 1.0);
            r = 1.0 + centered * centered * 2.0;
         } else if (normalizedAngle <= 1.5) {
            double spill = MathUtils.clamp((normalizedAngle - 1.0) / 0.5, 0.0, 1.0);
            r = -(0.5 + spill * 0.5);
         } else {
            r = -2.5;
         }

         this.lockCount = MathUtils.clamp(this.lockCount + r, 0.0, 100.0);
         double r1 = Math.abs(1.0 - this.lockCount / 100.0);
         this.inaccurate = Math.pow(r1, 1.5) * 40.0;
         this.noiseVec.rotateAxis(0.1, Math.random(), Math.random(), Math.random()).normalize();
         this.trackedPosition.set(pt).add(new Vector3d(this.noiseVec).mul(this.inaccurate));
      }
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.updateClosest();
   }

   public void tickServer() {
      super.tickServer();
      this.updateTrack();
      this.fireScanEvent();
      this.tickSound();
   }

   public void tickSound() {
      if (this.closestTracked != null && this.lockCount > 10.0 && !this.alarmCooldown.tick()) {
         double currentPitch = MathUtils.lerp(this.lockCount / 100.0, 1.0, 2.5);
         double currentDelay = 10.0;
         this.alarmCooldown.setLatchMax((int)currentDelay);
         this.alarmCooldown.latch();
         this.level()
            .m_5594_(
               null,
               BlockPos.m_274446_(ValkyrienSkies.toMinecraft(this.position())),
               (SoundEvent)SoundEvents.f_12216_.get(),
               SoundSource.BLOCKS,
               0.2F,
               (float)currentPitch
            );
      }
   }

   public void fireScanEvent() {
      if (this.closestTracked != null && this.lockCount > 75.0) {
         TaovServer.GAME_EVENT_BUS.fireEvent(new HellFireScanEvent(this.closestTracked.getId()));
      }
   }
}
