package com.verr1.taov.blocks.cannon_control;

import com.google.common.util.concurrent.AtomicDouble;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.blocks.TaovLinkController;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.mixinduck.ICannonAccess;
import com.verr1.taov.unstable.ai.api.IAIListener;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

public class CannonControllerBlockEntity extends TaovLinkController<ICannonAccess> implements IAIListener {
   public static final double MIN_CROSS_AIMING_DISTANCE = 150.0;
   protected double targetPitch = 0.0;
   protected double targetYaw = 0.0;
   protected boolean running = false;
   protected boolean crossAiming = false;
   protected double targetDistance = 1000.0;
   protected double rotationSpeed = 100.0;
   protected double smoothAngle = 20.0;
   private final List<ICannonAccess> cached = new ArrayList<>();

   public CannonControllerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::rotationSpeed, this::setRotationSpeed, TaovNetKeys.ROTATION_SPEED);
      this.registerDouble(this::smoothAngle, this::setSmoothAngle, TaovNetKeys.SMOOTH_ANGLE);
      this.registerDouble(this::targetYaw, this::setTargetYaw, TaovNetKeys.TARGET_YAW);
      this.registerDouble(this::targetPitch, this::setTargetPitch, TaovNetKeys.TARGET_PITCH);
      this.registerBoolean(this::running, this::setRunning, TaovNetKeys.RUNNING);
      this.registerBoolean(this::crossAiming, this::setCrossAiming, TaovNetKeys.CROSS_AIMING);
      this.panel().registerUnit(TaovNetKeys.FIRE, this::triggerFire);
      this.lazyTickRate = 30;
   }

   @Override
   public Class<ICannonAccess> clazz() {
      return ICannonAccess.class;
   }

   public boolean running() {
      return this.running;
   }

   public void setRunning(boolean running) {
      if (running != this.running) {
         this.running = running;
         if (running) {
            this.onStartRunning();
         } else {
            this.onStopRunning();
         }
      }
   }

   @Override
   public void onPreRestore() {
      if (this.f_58857_ != null) {
         this.getLinks().offsets().forEach(p -> this.level().m_7731_(p, Blocks.f_50016_.m_49966_(), 3));
      }
   }

   protected void onStartRunning() {
   }

   protected void onStopRunning() {
   }

   public void trySetOrReset() {
      if (this.running()) {
         this.tryAssembleAll();
      } else {
         this.tryDisassembleAll();
      }
   }

   public void triggerFire() {
      this.cached.forEach(c -> c.taov$fire(15, true));
      this.cached.forEach(c -> c.taov$fire(0, true));
   }

   public void tryAssembleAll() {
      this.cached.stream().filter(s -> !s.taov$isAssembled()).forEach(ICannonAccess::taov$assemble);
   }

   public void tryDisassembleAll() {
      this.cached.stream().filter(ICannonAccess::taov$isAssembled).forEach(ICannonAccess::taov$disassemble);
   }

   public void aimAt(Vec3 direction) {
      Vec3 norm = direction.m_82541_();
      this.targetPitch = (double)((float)Math.asin(norm.m_7098_()));
      this.targetYaw = (double)((float)Math.atan2(norm.m_7096_(), norm.m_7094_()));
   }

   public void reloadCannon(ItemStack stack) {
      this.cached.forEach(c -> c.taov$reloadCannon(stack, false));
   }

   public double getMaxReloadTime() {
      double reloadTime = 1.0;

      for (ICannonAccess c : this.cached) {
         double cannonReload = c.taov$getReloadTime();
         if (cannonReload > reloadTime) {
            reloadTime = cannonReload;
         }
      }

      return reloadTime;
   }

   public boolean setAdditionalSpread(float additionalSpread) {
      for (ICannonAccess c : this.cached) {
         if (!c.taov$setExtraSpread(additionalSpread)) {
            return false;
         }
      }

      return true;
   }

   public double getAutoFiringShootRange() {
      double range = 1000.0;

      for (ICannonAccess c : this.cached) {
         double cannonRange = 1.5 * c.taov$getCannonAddedLifetime() + 215.0;
         if (cannonRange < range) {
            range = cannonRange;
         }
      }

      return range;
   }

   public boolean canAutoControl() {
      for (ICannonAccess c : this.cached) {
         if (!c.taov$canAutoControl()) {
            return false;
         }
      }

      return true;
   }

   public void setAllowFireByRedstone(boolean allowFireByRedstone) {
      for (ICannonAccess c : this.cached) {
         c.taov$setAllowFireByRedstone(allowFireByRedstone);
      }
   }

   public void aimForceAt(Vec3 direction) {
      this.aimAt(direction);
      this.all().forEach(c -> {
         c.taov$setPitch((float)Math.toDegrees(this.targetPitch()));
         c.taov$setYaw((float)Math.toDegrees(this.targetYaw()));
      });
   }

   public void fixError() {
      AtomicDouble avg = new AtomicDouble(0.0);
      this.cached.forEach(c -> avg.addAndGet((double)c.taov$getYaw()));
      avg.set(avg.get() / (double)this.cached.size());
      this.all().forEach(c -> c.taov$setYaw((float)avg.get()));
      avg.set(0.0);
      this.cached.forEach(c -> avg.addAndGet((double)c.taov$getPitch()));
      avg.set(avg.get() / (double)this.cached.size());
      this.cached.forEach(c -> c.taov$setPitch((float)avg.get()));
   }

   public void tickCached() {
      this.cached.clear();
      this.cached.addAll(this.all());
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.tickCached();
      this.activeListenAI();
      this.trySetOrReset();
   }

   public void updateConnections() {
   }

   protected static double computeRotation(double target, double current, double smoothAngle, double rotationSpeed) {
      double err = MathUtils.angleReset(target - current);
      return MathUtils.clamp(-rotationSpeed * err / smoothAngle, rotationSpeed);
   }

   protected Vector3d crossAimingTargetModel() {
      double yawRad = Math.toRadians(this.targetYaw());
      double pitchRad = Math.toRadians(this.targetPitch());
      double cosPitch = Math.cos(pitchRad);
      Vector3d dir = new Vector3d(-Math.sin(yawRad) * cosPitch, Math.sin(pitchRad), Math.cos(yawRad) * cosPitch);
      double distance = Math.max(this.targetDistance(), 150.0);
      return dir.mul(distance).add(this.positionModel());
   }

   protected double crossAimingYaw(ICannonAccess ic, Vector3d targetModel) {
      Vector3d toTarget = new Vector3d(targetModel).sub(ValkyrienSkies.toJOML(ic.taov$getBlockPos().m_252807_()));
      return TaovMathUtils.nonNan(Math.toDegrees(Math.atan2(-toTarget.x(), toTarget.z())));
   }

   public void tickRotation() {
      if (!this.cached.isEmpty()) {
         Vector3d crossAimingTarget = this.crossAiming() ? this.crossAimingTargetModel() : null;
         this.cached.forEach(ic -> {
            float yaw = ic.taov$getYaw();
            float pitch = ic.taov$getPitch();
            ShipPhysics self = this.readSelf();
            double selfOmegaY = self.omega().y() * 180.0 / Math.PI;
            double aimYaw = crossAimingTarget == null ? this.targetYaw() : this.crossAimingYaw(ic, crossAimingTarget);
            float yawSpeed = (float)(computeRotation(aimYaw, (double)yaw, (double)((float)this.smoothAngle()), this.rotationSpeed()) - selfOmegaY);
            float pitchSpeed = (float)computeRotation(this.targetPitch(), (double)pitch, (double)((float)this.smoothAngle()), this.rotationSpeed());
            Direction dir = ic.taov$getInitialDirection();
            boolean flag = dir.m_122421_() == AxisDirection.POSITIVE == (dir.m_122434_() == Axis.X);
            float sgn = flag ? -1.0F : 1.0F;
            ic.taov$getPitchInterface().setSpeed(sgn * pitchSpeed);
            ic.taov$getYawInterface().setSpeed(yawSpeed);
         });
      }
   }

   public double getYaw() {
      return (double)this.cached.stream().findAny().map(ICannonAccess::taov$getYaw).orElse(0.0F).floatValue();
   }

   public double getPitch() {
      return (double)this.cached.stream().findAny().map(ICannonAccess::taov$getPitch).orElse(0.0F).floatValue();
   }

   public void tickServer() {
      super.tickServer();
      if (this.running) {
         this.tickRotation();
         this.tickAI();
      }
   }

   protected void tickAI() {
   }

   public double smoothAngle() {
      return this.smoothAngle;
   }

   public void setSmoothAngle(double smoothAngle) {
      this.smoothAngle = smoothAngle;
   }

   public double rotationSpeed() {
      return this.rotationSpeed;
   }

   public void setRotationSpeed(double rotationSpeed) {
      this.rotationSpeed = rotationSpeed;
   }

   public double targetYaw() {
      return this.targetYaw;
   }

   public void setTargetYaw(double targetYaw) {
      this.targetYaw = targetYaw;
   }

   public boolean crossAiming() {
      return this.crossAiming;
   }

   public void setCrossAiming(boolean crossAiming) {
      this.crossAiming = crossAiming;
   }

   public double targetDistance() {
      return this.targetDistance;
   }

   public void setTargetDistance(double targetDistance) {
      this.targetDistance = targetDistance;
   }

   public double targetPitch() {
      return this.targetPitch;
   }

   public void setTargetPitch(double targetPitch) {
      this.targetPitch = targetPitch;
   }
}
