package com.verr1.taov.blocks.ai_helm;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalControlContext;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.peripherals.AIHelmPlant;
import com.verr1.taov.foundation.vs.attachments.AIHelmForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalHelm;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public class AIHelmBlockEntity extends TaovBlockEntityBase implements IPlant, INavalControlContext {
   public static final Consumer<Double> EMPTY = d -> {
   };
   protected double thrust = 0.0;
   protected double pivot = 0.0;
   protected final HelmControlProperty property = new HelmControlProperty();
   protected final AIHelmPlant plant = new AIHelmPlant(this);
   protected final HelmControlContext context = new HelmControlContext();

   public AIHelmBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::thrust, this::setThrust, TaovNetKeys.THRUST);
      this.registerDouble(this::pivot, this::setPivot, TaovNetKeys.PIVOT);
      this.registerDouble(this::actualDrive, EMPTY, TaovNetKeys.LERPED_THRUST);
      this.registerDouble(this::actualPivot, EMPTY, TaovNetKeys.LERPED_PIVOT);
      this.registerDouble(() -> this.context.lerpedCoupledPivot(this.property.fwdCoupleRatio), EMPTY, TaovNetKeys.COUPLED_PIVOT);
      this.registerDouble(this::actualFwdVel, EMPTY, TaovNetKeys.FWD);
      this.registerDouble(this::actualPvtOmg, EMPTY, TaovNetKeys.PVT);
      this.registerDouble(this::rotDamp, this::setRotDamp, TaovNetKeys.ROT_DAMP);
      this.registerDouble(this::pivotDrive, this::setPivotDrive, TaovNetKeys.ROT_PIVOT_DRIVE);
      this.registerDouble(this::rotStabDrive, this::setRotStabDrive, TaovNetKeys.ROT_STAB_DRIVE);
      this.registerDouble(this::fwdDriveDrive, this::setFwdDriveDrive, TaovNetKeys.FWD_DRIVE_DRIVE);
      this.registerDouble(this::fwdDamp, this::setFwdDamp, TaovNetKeys.FWD_DAMP);
      this.registerDouble(this::fwdCoupleRatio, this::setFwdCoupleRatio, TaovNetKeys.FWD_COUPLE_RATIO);
      this.registerDouble(this::cruiseMaxAcceleration, this::setCruiseMaxAcceleration, TaovNetKeys.CRUISE_MAX_ACC);
      this.registerDouble(this::cruiseMaxAngularAcceleration, this::setCruiseMaxAngularAcceleration, TaovNetKeys.CRUISE_MAX_OMEGA);
      this.registerDouble(this::cruiseAccelerationRate, this::setCruiseAccelerationRate, TaovNetKeys.CRUISE_ACC_RATE);
      this.registerDouble(this::cruiseAngularAccelerationRate, this::setCruiseAngularAccelerationRate, TaovNetKeys.CRUISE_OMEGA_RATE);
      this.lazyTickRate = 6;
   }

   protected double actualFwdVel() {
      return this.readSelf().velocity().dot(this.front());
   }

   protected double actualPvtOmg() {
      return this.readSelf().omega().dot(this.up());
   }

   public LogicalHelm getLogical() {
      return new LogicalHelm(this.frontLocal(), this.thrust(), this.pivot(), this.context, this.property);
   }

   @Override
   public void setDeviceName(String name) {
      this.setName(name);
   }

   @Override
   public String deviceName() {
      return this.getName();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.syncInducer(AIHelmForceInducer::getOrCreate, this::getLogical);
      this.activeListenAI();
      this.activeJoinAI();
   }

   public double thrust() {
      return this.thrust;
   }

   @Override
   public void setThrust(double thrust) {
      this.thrust = thrust;
   }

   public double pivot() {
      return this.pivot;
   }

   @Override
   public void setPivot(double pivot) {
      this.pivot = pivot;
   }

   public void setRotDamp(double val) {
      this.property.rotDamp = -Math.max(0.0, val);
   }

   public double rotDamp() {
      return -this.property.rotDamp;
   }

   public void setPivotDrive(double val) {
      this.property.rotPivotDrive = Math.max(0.0, val);
   }

   public double pivotDrive() {
      return this.property.rotPivotDrive;
   }

   public double cruiseAccelerationRate() {
      return this.property.cruiseAccelerationRate;
   }

   public void setCruiseAccelerationRate(double cruiseAccelerationRate) {
      this.property.cruiseAccelerationRate = cruiseAccelerationRate;
   }

   public double cruiseMaxAcceleration() {
      return this.property.cruiseMaxAcceleration;
   }

   public void setCruiseMaxAcceleration(double cruiseMaxAcceleration) {
      this.property.cruiseMaxAcceleration = cruiseMaxAcceleration;
   }

   public double cruiseAngularAccelerationRate() {
      return this.property.cruiseAngularAccelerationRate;
   }

   public void setCruiseAngularAccelerationRate(double cruiseAngularAccelerationRate) {
      this.property.cruiseAngularAccelerationRate = cruiseAngularAccelerationRate;
   }

   public double cruiseMaxAngularAcceleration() {
      return this.property.cruiseMaxAngularAcceleration;
   }

   public void setCruiseMaxAngularAcceleration(double cruiseMaxAngularAcceleration) {
      this.property.cruiseMaxAngularAcceleration = cruiseMaxAngularAcceleration;
   }

   public double rotStabDrive() {
      return this.property.rotStabDrive;
   }

   public void setRotStabDrive(double val) {
      this.property.rotStabDrive = Math.max(0.0, val);
   }

   public double fwdDriveDrive() {
      return this.property.fwdThrustDrive;
   }

   public void setFwdDriveDrive(double val) {
      this.property.fwdThrustDrive = Math.max(0.0, val);
   }

   public double fwdDamp() {
      return -this.property.fwdDamp;
   }

   public void setFwdDamp(double val) {
      this.property.fwdDamp = -Math.abs(val);
   }

   public double fwdCoupleRatio() {
      return this.property.fwdCoupleRatio;
   }

   public void setFwdCoupleRatio(double val) {
      this.property.fwdCoupleRatio = val;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   public double actualDrive() {
      return this.context.lerpedThrust;
   }

   public double actualPivot() {
      return this.context.lerpedPivot;
   }
}
