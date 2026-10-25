package com.verr1.taov.unstable.ai.game.cruiser;

import com.verr1.controlcraft.content.compact.shaolib.ShaoLibCompact;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.unstable.ai.api.IAirContext;
import com.verr1.taov.unstable.util.LazyRandom;
import com.verr1.taov.unstable.valkyrienskies.controls.AIControlUtils;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AirBaseAwareness {
   private final List<LazyRandom> lazyRandoms;
   private double stuckScore = 0.0;
   private final CruiseState state = new CruiseState();
   private double max_stuck_score = 200.0;
   private double max_attack_score = 200.0;
   private final Vector3d cruiseTarget = new Vector3d();
   private final Vector3d targetPosition = new Vector3d();
   private final Vector3d targetVelocity = new Vector3d();
   private final Vector3d currentPosition = new Vector3d();
   private final Vector3d currentVelocity = new Vector3d();
   private final Vector3d currentFront = new Vector3d();
   private final IAirContext context;
   private double currentHeight = 0.0;
   private double headingObstacleDistance = 0.0;
   private int lazyTickCounter = 0;
   private int lazyTickRate = 0;

   public void tickAltitude() {
      Level world = this.context.world();
      if (world != null) {
         int x = (int)this.currentPosition.x();
         int z = (int)this.currentPosition.z();
         double height = (double)world.m_6924_(Types.WORLD_SURFACE, x, z);
         this.currentHeight = this.currentPosition.y() - height;
         long shipId = this.context.shipId();
         Vec3 start = ValkyrienSkies.toMinecraft(this.currentPosition.fma(10.0, this.currentFront, new Vector3d()));
         Vec3 end = ValkyrienSkies.toMinecraft(this.currentPosition.fma(this.context.cruiseVelocity() * 3.0, this.currentFront, new Vector3d()));
         new ClipContext(
            ValkyrienSkies.toMinecraft(this.currentPosition),
            ValkyrienSkies.toMinecraft(this.currentPosition.fma(this.context.cruiseVelocity() * 3.0, this.currentFront, new Vector3d())),
            Block.COLLIDER,
            Fluid.ANY,
            null
         );
         BlockHitResult result = ShaoLibCompact.fastClip((ServerLevel)world, start, end);
         this.headingObstacleDistance = result.m_82450_().m_82554_(ValkyrienSkies.toMinecraft(this.currentPosition));
      }
   }

   public double currentHeight() {
      return this.currentHeight;
   }

   public double currentObstacleDistance() {
      return this.headingObstacleDistance;
   }

   public AirBaseAwareness(IAirContext context) {
      this.context = context;
      AtomicInteger delay = new AtomicInteger(0);
      this.lazyRandoms = ArrayUtils.ListOf(10, () -> new LazyRandom(20 * delay.getAndIncrement()));
   }

   private void tickRandoms() {
      this.lazyRandoms.forEach(LazyRandom::next);
   }

   public double peekRandom(int index) {
      if (index >= 0 && index < this.lazyRandoms.size()) {
         return this.lazyRandoms.get(index).peek();
      } else {
         throw new IndexOutOfBoundsException("Index: " + index + ", Size: " + this.lazyRandoms.size());
      }
   }

   public double closingRate() {
      Vector3dc rel = this.targetPosition.sub(this.currentPosition, new Vector3d());
      Vector3dc vr = AIControlUtils.projection(this.targetVelocity.sub(this.currentVelocity, new Vector3d()), rel);
      double closing = vr.dot(rel);
      return rel.length() / (1.0E-8 + vr.length()) * -Math.signum(closing);
   }

   private void tickStuck() {
      if (this.currentVelocity().length() / this.context.cruiseVelocity() < 0.2) {
         this.stuckScore = MathUtils.clamp(this.stuckScore + 1.0, 0.0, this.max_stuck_score);
      } else {
         this.stuckScore = MathUtils.clamp(this.stuckScore - 3.0, 0.0, this.max_stuck_score);
      }
   }

   public boolean shouldDiscard() {
      return this.stuckScore > 0.9 * this.max_stuck_score;
   }

   public void resetStuckScore() {
      this.stuckScore = 0.0;
   }

   public double frontAngle() {
      Vector3dc relative = this.targetRelative();
      return relative.angle(this.currentFront);
   }

   public void tick() {
      this.lazyTick();
      this.tickStuck();
      this.tickRandoms();
   }

   public void lazyTick() {
      if (this.lazyTickCounter-- <= 0) {
         this.lazyTickCounter = this.lazyTickRate;
         this.tickAltitude();
      }
   }

   public void overrideTarget(
      @NotNull Vector3dc targetPosition, @NotNull Vector3dc targetVelocity, @NotNull Vector3dc cruiseTarget, @NotNull Vector3dc currentFront
   ) {
      this.targetPosition.set(targetPosition);
      this.targetVelocity.set(targetVelocity);
      this.currentFront.set(currentFront);
      this.cruiseTarget.set(cruiseTarget);
   }

   public void overrideDual(@NotNull Vector3dc currentPosition, @NotNull Vector3dc currentVelocity) {
      this.currentPosition.set(currentPosition);
      this.currentVelocity.set(currentVelocity);
   }

   public CruiseState state() {
      return this.state;
   }

   public Vector3d targetPosition() {
      return new Vector3d(this.targetPosition);
   }

   public Vector3d targetVelocity() {
      return new Vector3d(this.targetVelocity);
   }

   public Vector3d currentPosition() {
      return new Vector3d(this.currentPosition);
   }

   public Vector3dc currentVelocity() {
      return new Vector3d(this.currentVelocity);
   }

   public Vector3d targetRelative() {
      return this.targetPosition.sub(this.currentPosition, new Vector3d());
   }

   public boolean isInLossCone(double coneRadius) {
      double dh = this.targetRelative().length();
      double beta = dh > coneRadius ? Math.asin(coneRadius / (dh + 1.0E-8)) : Math.PI / 2;
      double gamma = this.frontAngle();
      return gamma > Math.PI - beta;
   }

   public double distance() {
      return this.targetRelative().length();
   }

   public double safeDistance() {
      return Math.max(this.targetVelocity().length(), this.context.cruiseVelocity()) * 1.5 * this.context.extremeRadius() / this.context.cruiseVelocity();
   }
}
