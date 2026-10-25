package com.verr1.taov.blocks.ai_flight;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovBlockEntityBase;
import com.verr1.taov.foundation.ai.context.air.AirController;
import com.verr1.taov.foundation.ai.context.air.AirCrashEffect;
import com.verr1.taov.foundation.ai.context.air.IAirControlContext;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.ai.pathing.dwa.DwaCompositeResult;
import com.verr1.taov.foundation.ai.pathing.dwa.IDwaResult;
import com.verr1.taov.foundation.ai.pathing.dwa.space.DwaSpacePredictor;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.foundation.peripherals.AIFlightPlant;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import com.verr1.taov.foundation.vs.contexts.LogicalAir;
import com.verr1.taov.unstable.util.LazyTicker;
import java.awt.Color;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public class AIFlightBlockEntity extends TaovBlockEntityBase implements IAirParamsContext, IPlant, IAirControlContext {
   private final LazyTicker debugTicker = new LazyTicker(60, this::_debug_predict);
   private final AtomicReference<List<Vector3i>> debug_cached_path = new AtomicReference<>(List.of());
   private double generalGain = 0.7;
   private double gainYaw = 3.0;
   private double gainPitch = 8.0;
   private double gainAggressiveRoll = 15.0;
   private double gainLevelingRoll = 3.0;
   private double angleTolerance = 40.0;
   private double maxTwistOmega = 8.0;
   private double maxYawOmega = 1.0;
   private double maxPitchOmega = 1.2;
   private double idealSpeed = 0.0;
   private double maxDeltaVelocity = 1.0;
   private double gainVelocity = 10.0;
   private double w2vExtraDrag = 0.05;
   private double basicFwdDrag = 0.05;
   private double speed = 0.0;
   private final AirController controller = new AirController(this);
   private final AirCrashEffect crashEffect = new AirCrashEffect(this);
   private final AIFlightPlant plant = new AIFlightPlant(this);
   private boolean _debug_last_static = true;

   public AIFlightBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerDouble(this::generalGain, this::setGeneralGain, TaovNetKeys.GENERAL_GAIN);
      this.registerDouble(this::gainYaw, this::setGainYaw, TaovNetKeys.GAIN_YAW);
      this.registerDouble(this::gainPitch, this::setGainPitch, TaovNetKeys.GAIN_PITCH);
      this.registerDouble(this::gainAggressiveRoll, this::setGainAggressiveRoll, TaovNetKeys.GAIN_AGGRESSIVE_ROLL);
      this.registerDouble(this::gainLevelingRoll, this::setGainLevelingRoll, TaovNetKeys.GAIN_LEVELING_ROLL);
      this.registerDouble(this::angleTolerance, this::setAngleTolerance, TaovNetKeys.ANGLE_TOLERANCE);
      this.registerDouble(this::maxTwistOmega, this::setMaxTwistOmega, TaovNetKeys.MAX_TWIST_OMEGA);
      this.registerDouble(this::maxYawOmega, this::setMaxYawOmega, TaovNetKeys.MAX_YAW_OMEGA);
      this.registerDouble(this::maxPitchOmega, this::setMaxPitchOmega, TaovNetKeys.MAX_PITCH_OMEGA);
      this.registerDouble(this::speed, this::setSpeed, TaovNetKeys.SPEED);
      this.registerDouble(this::idealSpeed, this::setIdealSpeed, TaovNetKeys.IDEAL_SPEED);
      this.registerDouble(this::maxDeltaVelocity, this::setMaxDeltaVelocity, TaovNetKeys.MAX_DELTA_VELOCITY);
      this.registerDouble(this::gainVelocity, this::setGainVelocity, TaovNetKeys.GAIN_VELOCITY);
      this.registerDouble(this::w2vExtraDrag, this::setW2vExtraDrag, TaovNetKeys.W2V_EXTRA_DRAG);
      this.registerDouble(this::basicFwdDrag, this::setBasicFwdDrag, TaovNetKeys.BASIC_FWD_DRAG);
      this.registerBoolean(this::isManual, this::setManual, TaovNetKeys.MANUAL);
      this.buildRegistry(TaovNetKeys.CRASH_SYNC)
         .withBasic(SerializePort.of(this::isCrashed, this::setCrash, SerializeUtils.BOOLEAN))
         .dispatchToSync()
         .runtimeOnly()
         .register();
      this.panel().registerUnit(TaovNetKeys.CRASH, this::startCrash);
      this.panel().registerUnit(TaovNetKeys.UN_CRASH, this::unsetCrash);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.syncInducer(AIAirForceInducer::getOrCreate, this::getLogical);
      this.activeJoinAI();
   }

   public LogicalAir getLogical() {
      return new LogicalAir(this.controller, this.crashEffect, this, this.crashEffect.crashed());
   }

   @Override
   public void setDeviceName(String name) {
      this.setName(name);
   }

   @Override
   public String deviceName() {
      return this.getName();
   }

   public void startCrash() {
      this.setCrash(true);
   }

   public void unsetCrash() {
      this.setCrash(false);
   }

   public boolean isCrashed() {
      return this.crashEffect.crashed();
   }

   public void setCrash(boolean crash) {
      this.crashEffect.setCrash(crash);
      this.syncForAllPlayers(true, new NetworkKey[]{TaovNetKeys.CRASH_SYNC});
   }

   @Override
   public void onDiscard() {
      this.crashEffect.unsetCrash();
   }

   public void setViewX(double x) {
      this.controller.overrideTargetDirectionX(x);
   }

   public void setViewY(double y) {
      this.controller.overrideTargetDirectionY(y);
   }

   public void setViewZ(double z) {
      this.controller.overrideTargetDirectionZ(z);
   }

   public void setManualPitch(double pitchOmega) {
      this.controller.pitchManual(pitchOmega);
   }

   public void setManualYaw(double yawOmega) {
      this.controller.yawManual(yawOmega);
   }

   public void setManualRoll(double rollOmega) {
      this.controller.rollManual(rollOmega);
   }

   public boolean isManual() {
      return this.controller.isManualControl();
   }

   @Override
   public void setManual(boolean manual) {
      this.controller.setManualControl(manual);
   }

   @Override
   public void overrideTargetDirection(Vector3dc directionWc) {
      this.controller.overrideTargetDirection(MathUtils.nonNan(directionWc));
   }

   @Override
   public void overrideTargetDirectionX(double x) {
      this.controller.overrideTargetDirectionX(x);
   }

   @Override
   public void overrideTargetDirectionY(double y) {
      this.controller.overrideTargetDirectionY(y);
   }

   @Override
   public void overrideTargetDirectionZ(double z) {
      this.controller.overrideTargetDirectionZ(z);
   }

   @Override
   public void rollManual(double rollOmega) {
      this.controller.rollManual(rollOmega);
   }

   @Override
   public void yawManual(double yawOmega) {
      this.controller.yawManual(yawOmega);
   }

   @Override
   public void pitchManual(double pitchOmega) {
      this.controller.pitchManual(pitchOmega);
   }

   @Override
   public void setSpeed(double speed) {
      this.speed = Math.min(this.idealSpeed, speed);
   }

   public void setGeneralGain(double generalGain) {
      this.generalGain = generalGain;
   }

   public void setGainYaw(double gainYaw) {
      this.gainYaw = gainYaw;
   }

   public void setGainPitch(double gainPitch) {
      this.gainPitch = gainPitch;
   }

   public void setGainAggressiveRoll(double gainAggressiveRoll) {
      this.gainAggressiveRoll = gainAggressiveRoll;
   }

   public void setGainLevelingRoll(double gainLevelingRoll) {
      this.gainLevelingRoll = gainLevelingRoll;
   }

   public void setAngleTolerance(double angleTolerance) {
      this.angleTolerance = angleTolerance;
   }

   public void setMaxTwistOmega(double maxTwistOmega) {
      this.maxTwistOmega = maxTwistOmega;
   }

   public void setMaxYawOmega(double maxYawOmega) {
      this.maxYawOmega = maxYawOmega;
   }

   public void setMaxPitchOmega(double maxPitchOmega) {
      this.maxPitchOmega = maxPitchOmega;
   }

   public void setIdealSpeed(double speed) {
      this.idealSpeed = speed;
   }

   @Override
   public Vector3dc currentDirection() {
      return this.controller.currentDirection();
   }

   public void setMaxDeltaVelocity(double maxDeltaVelocity) {
      this.maxDeltaVelocity = maxDeltaVelocity;
   }

   public void setGainVelocity(double gainVelocity) {
      this.gainVelocity = gainVelocity;
   }

   public void setW2vExtraDrag(double w2vExtraDrag) {
      this.w2vExtraDrag = w2vExtraDrag;
   }

   public void setBasicFwdDrag(double basicFwdDrag) {
      this.basicFwdDrag = basicFwdDrag;
   }

   @Override
   public double generalGain() {
      return this.generalGain;
   }

   @Override
   public double gainYaw() {
      return this.gainYaw;
   }

   @Override
   public double gainPitch() {
      return this.gainPitch;
   }

   @Override
   public double gainAggressiveRoll() {
      return this.gainAggressiveRoll;
   }

   @Override
   public double gainLevelingRoll() {
      return this.gainLevelingRoll;
   }

   @Override
   public double angleTolerance() {
      return this.angleTolerance;
   }

   @Override
   public double maxTwistOmega() {
      return this.maxTwistOmega;
   }

   @Override
   public double maxYawOmega() {
      return this.maxYawOmega;
   }

   @Override
   public double maxPitchOmega() {
      return this.maxPitchOmega;
   }

   @Override
   public double idealSpeed() {
      return this.idealSpeed;
   }

   @Override
   public double speed() {
      return this.speed;
   }

   @Override
   public double maxDeltaVelocity() {
      return this.maxDeltaVelocity;
   }

   @Override
   public double gainVelocity() {
      return this.gainVelocity;
   }

   @Override
   public double w2vExtraDrag() {
      return this.w2vExtraDrag;
   }

   @Override
   public double basicFwdDrag() {
      return this.basicFwdDrag;
   }

   @NotNull
   public NamedComponent plant() {
      return this.plant;
   }

   public void tickClient() {
      super.tickClient();
      this.crashEffect.tickClient();
   }

   public void _debug_trigger_predict() {
      boolean current_static = this.isStatic();
      if (this._debug_last_static && !current_static) {
         ControlCraftServer.SERVER_EXECUTOR.executeLater(this::_debug_predict, 2);
      }

      this._debug_last_static = current_static;
   }

   public void _debug_render() {
      TaovDebugUtils.safeRenderPath(this.debug_cached_path.get(), Color.RED, this.m_58899_().m_123344_(), 10);
   }

   public void _debug_predict() {
      DwaSpacePredictor predictor = new DwaSpacePredictor(this.readSelf(), this.controller, this);
      Vector3dc directionInput = this.controller.targetDirection();
      IDwaResult result0 = predictor.predict(directionInput, 3.0, 4.0, 2.0, 0.016666666666666666);
      IDwaResult result1 = predictor.predict(directionInput, 3.0, -4.0, 2.0, 0.016666666666666666);
      IDwaResult combined = DwaCompositeResult.of(result1, result0);
      this.debug_cached_path.set(combined.points());
   }
}
