package com.verr1.taov.experimental_naval.weapon.big_cannon;

import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.receiver.PeripheralInterfaceBlockEntity;
import com.verr1.controlcraft.content.blocks.spinalyzer.SpinalyzerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.content.cctweaked.peripheral.SpinalyzerPeripheral;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.PeripheralNetwork.PeripheralKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryController;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryHandle;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryId;
import com.verr1.taov.experimental_naval.weapon.NavalBatteryView;
import com.verr1.taov.experimental_naval.weapon.NavalWeaponRole;
import com.verr1.taov.experimental_naval.weapon.aim.NavalAimQuery;
import com.verr1.taov.experimental_naval.weapon.aim.NavalAimTrackingPhase;
import com.verr1.taov.experimental_naval.weapon.aim.NavalAimTrackingState;
import com.verr1.taov.experimental_naval.weapon.aim.NavalAimTrackingUpdate;
import com.verr1.taov.experimental_naval.weapon.aim.NavalTwoStageAimConfig;
import com.verr1.taov.experimental_naval.weapon.aim.TwoStageStandardBallisticAimSolver;
import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallistics;
import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallisticsProfile;
import com.verr1.taov.experimental_naval.weapon.ballistics.NavalWeaponBallisticsType;
import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryControlState;
import com.verr1.taov.experimental_naval.weapon.feedback.NavalBatteryFeedback;
import com.verr1.taov.experimental_naval.weapon.impl.DefaultNavalBatteryView;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryAutonomyLevel;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryAutonomySnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryMountSnapshot;
import com.verr1.taov.experimental_naval.weapon.mount.NavalBatteryReadinessSnapshot;
import com.verr1.taov.experimental_naval.weapon.order.NavalAimPolicy;
import com.verr1.taov.experimental_naval.weapon.order.NavalBatteryOrder;
import com.verr1.taov.experimental_naval.weapon.order.NavalEngagementMode;
import com.verr1.taov.experimental_naval.weapon.order.NavalFireDiscipline;
import com.verr1.taov.experimental_naval.weapon.order.NavalTargetTrack;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.type.descriptive.FireMode;
import com.verr1.taov.foundation.type.descriptive.ReloadMode;
import com.verr1.taov.util.TaovMathUtils;
import com.verr1.taov.util.VariableTicker;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBd;

public class ExperimentalBigCannonControllerBlockEntity extends CannonControllerBlockEntity implements NavalBatteryHandle {
   public static final String DEBUG_ORDER_SOURCE = "debug_target";
   public static final NetworkKey EXP_DEBUG_TARGET = NetworkKey.create("naval_big_cannon_debug_target");
   protected final VariableTicker aimWorker = new VariableTicker(this::scheduleAim);
   protected final VariableTicker fireWorker = new VariableTicker(this::scheduleFire);
   protected final SmartInventory inventory = new SmartInventory(2, this);
   protected final TwoStageStandardBallisticAimSolver aimSolver = new TwoStageStandardBallisticAimSolver();
   protected final NavalBatteryController controller = new ExperimentalBigCannonControllerBlockEntity.Controller();
   protected NavalAimTrackingState aimTrackingState = NavalAimTrackingState.idle();
   protected String batterySlotKey;
   protected String batteryDisplayName;
   protected NavalWeaponRole batteryRole = NavalWeaponRole.MAIN_BATTERY;
   protected FireMode fireMode = FireMode.FLAT;
   protected ReloadMode reloadMode = ReloadMode.FIXED_TIME;
   protected String debugTargetName = "";
   protected NavalBatteryOrder currentOrder = NavalBatteryOrder.idle();
   protected NavalBatteryFeedback currentFeedback = NavalBatteryFeedback.idle();
   protected double shootRange = 550.0;
   protected double rangeLeft = 60.0;
   protected double rangeRight = 60.0;
   protected double rangeLockLeft = 0.0;
   protected double rangeLockRight = 0.0;
   protected double rangeUp = 60.0;
   protected double rangeDown = -7.0;
   protected double aimYOffset = -4.0;
   protected double baseReloadTime = 7.0;
   protected double maxReloadTime = 14.0;
   protected double maxReloadDistance = 50.0;
   protected double minReloadDistance = 350.0;
   protected double sigma = 1.3;
   protected double spreadCoefficient = 4.2;
   protected double spreadConstant = 1.9;
   protected double muzzleSpeed = 160.0;
   protected double dragCoefficient = 0.01;
   protected double gravity = 0.05;
   protected final Vector3d cannonCenterOffset = new Vector3d();
   protected double barrelLength = 0.0;
   protected final NavalTwoStageAimConfig aimConfig = NavalTwoStageAimConfig.standard();
   protected double currentAimYaw = 0.0;
   protected double currentAimPitch = 0.0;
   protected double currentAimDist = 0.0;
   protected double shots = 0.2;
   protected double pitchSpreadOffset = 0.0;
   protected double yawSpreadOffset = 0.0;
   protected final Vector3d lastDebugTargetPosition = new Vector3d();
   protected final Vector3d debugTargetVelocity = new Vector3d();
   protected long lastDebugTargetSampleTick = Long.MIN_VALUE;

   public ExperimentalBigCannonControllerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.batterySlotKey = "naval_big_cannon@" + pos.m_123344_();
      this.batteryDisplayName = this.batterySlotKey;
      this.registerDouble(this::shootRange, this::setShootRange, TaovNetKeys.SHOOT_RANGE);
      this.registerDouble(this::rangeLeft, this::setRangeLeft, TaovNetKeys.RANGE_LEFT);
      this.registerDouble(this::rangeRight, this::setRangeRight, TaovNetKeys.RANGE_RIGHT);
      this.registerDouble(this::rangeLockLeft, this::setRangeLockLeft, TaovNetKeys.RANGE_LOCK_LEFT);
      this.registerDouble(this::rangeLockRight, this::setRangeLockRight, TaovNetKeys.RANGE_LOCK_RIGHT);
      this.registerDouble(this::rangeUp, this::setRangeUp, TaovNetKeys.RANGE_UP);
      this.registerDouble(this::rangeDown, this::setRangeDown, TaovNetKeys.RANGE_DOWN);
      this.registerDouble(this::getAimYOffset, this::setAimYOffset, TaovNetKeys.AIM_Y_OFFSET);
      this.registerDouble(this::getGravity, this::setGravity, TaovNetKeys.GRAVITY);
      this.registerDouble(this::getCharge, this::setCharge, TaovNetKeys.CHARGES);
      this.registerDouble(this::getCd, this::setCd, TaovNetKeys.CD);
      this.registerVector3d(this::cannonCenterOffset, this::setCannonCenterOffset, TaovNetKeys.CANNON_CENTER_OFFSET);
      this.registerDouble(this::barrelLength, this::setBarrelLength, TaovNetKeys.BARREL_LENGTH);
      this.registerDouble(this::baseReloadTime, this::setBaseReloadTime, TaovNetKeys.BASE_RELOAD_TIME);
      this.registerDouble(this::maxReloadTime, this::setMaxReloadTime, TaovNetKeys.MAX_RELOAD_TIME);
      this.registerDouble(this::maxReloadDistance, this::setMaxReloadDistance, TaovNetKeys.MAX_RELOAD_RANGE);
      this.registerDouble(this::minReloadDistance, this::setMinReloadDistance, TaovNetKeys.MIN_RELOAD_RANGE);
      this.registerDouble(this::sigma, this::setSigma, TaovNetKeys.SIGMA);
      this.registerDouble(this::spreadCoefficient, this::setSpreadCoefficient, TaovNetKeys.SPREAD_COEFFICIENT);
      this.registerDouble(this::spreadConstant, this::setSpreadConstant, TaovNetKeys.SPREAD_CONSTANT);
      this.registerEnum(this::mode, this::setMode, FireMode.class, TaovNetKeys.FIRE_MODE);
      this.registerEnum(this::getReloadMode, this::setReloadMode, ReloadMode.class, TaovNetKeys.RELOAD_MODE);
      this.registerString(this::debugTargetName, this::setDebugTargetName, EXP_DEBUG_TARGET);
      this.buildRegistry(TaovNetKeys.INVENTORY)
         .withBasic(SerializePort.of(this::getInventory, this::setInventory, SerializeUtils.UNIT))
         .withClient((ClientBuffer)ClientBuffer.UNIT.get())
         .register();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }

   @Override
   public void tickServer() {
      this.syncDebugTargetOrder();
      super.tickServer();
   }

   @Override
   protected void tickAI() {
      if (!this.canAutoControl()) {
         this.currentFeedback = new NavalBatteryFeedback(
            NavalBatteryControlState.DISABLED,
            this.currentOrder.orderKey(),
            this.currentOrder.target().targetKey(),
            0,
            0.0,
            0.0,
            0.0,
            0.0,
            0.0,
            false,
            true,
            "mount_cannot_auto_control"
         );
      } else if (this.currentOrder.isExpired(this.level().m_46467_())) {
         this.clearCurrentOrder("order_expired");
      } else if (this.currentOrder.isIdle()) {
         this.currentFeedback = NavalBatteryFeedback.idle();
         this.aimTrackingState = NavalAimTrackingState.idle();
      } else {
         this.aimWorker.tick();
         this.fireWorker.tick();
      }
   }

   @NotNull
   @Override
   public NavalBatteryView view() {
      return new DefaultNavalBatteryView(
         this.id(), this.batteryDisplayName, this.batteryRole, this.mountSnapshot(), this.readinessSnapshot(), this.ballistics(), this.autonomy()
      );
   }

   @NotNull
   @Override
   public NavalBatteryController controller() {
      return this.controller;
   }

   @NotNull
   @Override
   public NavalBatteryFeedback feedback() {
      return this.currentFeedback;
   }

   @NotNull
   @Override
   public NavalBatteryId id() {
      return NavalBatteryId.of(this.getShipOrGroundID(), this.batterySlotKey);
   }

   public void scheduleAim(VariableTicker.TickCallback callback) {
      NavalAimQuery query = this.currentAimQuery();
      if (query == null) {
         callback.setCooldownTicks(5);
         this.currentFeedback = NavalBatteryFeedback.cleared("missing_query");
      } else {
         NavalAimTrackingUpdate update = this.aimSolver.solve(query, this.aimTrackingState, this.aimConfig);
         this.aimTrackingState = update.nextState();
         this.currentFeedback = this.feedbackFromUpdate(update, query);
         if (!update.commandedSolution().isUsable()) {
            callback.setCooldownTicks(5);
         } else {
            Vector3d localAimDirection = this.readSelf().w2sTransform().transformDirection(update.commandedSolution().aimDirectionWorld(), new Vector3d());
            if (localAimDirection.lengthSquared() < 1.0E-8) {
               callback.setCooldownTicks(5);
            } else {
               localAimDirection.normalize();
               this.currentAimYaw = clampYaw(Math.toDegrees(Math.atan2(-localAimDirection.x(), localAimDirection.z())) + this.yawSpreadOffset);
               this.currentAimPitch = MathUtils.clamp(
                  Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, localAimDirection.y())))) + this.pitchSpreadOffset, this.rangeDown, this.rangeUp
               );
               this.currentAimDist = query.relativeTargetPosition().length();
               this.setTargetYaw(TaovMathUtils.nonNan(this.currentAimYaw));
               this.setTargetPitch(TaovMathUtils.nonNan(this.currentAimPitch));
               callback.setCooldownTicks(2);
            }
         }
      }
   }

   public void scheduleFire(VariableTicker.TickCallback callback) {
      if (this.currentOrder.isIdle()) {
         callback.setCooldownTicks(10);
      } else if (this.currentOrder.autoFire() && !this.currentOrder.fireDiscipline().holdsFire()) {
         if (this.aimTrackingState.phase() != NavalAimTrackingPhase.LOCKED) {
            callback.setCooldownTicks(2);
         } else if (!this.safeYaw(this.currentAimYaw)) {
            callback.setCooldownTicks(10);
         } else {
            double yawError = Math.abs(MathUtils.angleReset(this.getYaw() - this.currentAimYaw));
            double pitchError = Math.abs(MathUtils.angleReset(this.getPitch() - this.currentAimPitch));
            if (!(yawError > 5.0) && !(pitchError > 3.0)) {
               this.triggerFire();
               this.shots = this.shots < 2.0 ? this.shots + 0.1 : this.shots;
               double reloadTime = this.reloadMode == ReloadMode.RANGE_VARY
                  ? rangedReloadTimeDist(this.maxReloadDistance, this.minReloadDistance, this.currentAimDist, this.baseReloadTime, this.maxReloadTime)
                  : this.baseReloadTime;
               double spreadCoeff = (2.0 / Math.exp(this.shots) + 1.0)
                  * (this.spreadCoefficient / 2.0 + this.spreadConstant * 50.0 / Math.max(1.0, this.currentAimDist));
               this.yawSpreadOffset = spreadCoeff * TaovMathUtils.nextGaussian(this.sigma);
               this.pitchSpreadOffset = spreadCoeff * TaovMathUtils.nextGaussian(this.sigma) / 8.0;
               callback.setCooldownTicks((int)Math.max(1.0, reloadTime * 20.0));
            } else {
               callback.setCooldownTicks(2);
            }
         }
      } else {
         callback.setCooldownTicks(5);
      }
   }

   protected NavalAimQuery currentAimQuery() {
      if (!this.currentOrder.isIdle() && !this.currentOrder.target().isEmpty()) {
         Vector3d shooterPosition = this.estimatedMuzzlePositionWorld();
         return this.currentOrder.target().position().distance(shooterPosition) > this.shootRange
            ? null
            : new NavalAimQuery(
               this.currentOrder.orderKey(),
               this.level().m_46467_(),
               shooterPosition,
               new Vector3d(this.readSelf().velocity()),
               this.currentOrder.target().position(),
               this.currentOrder.target().velocity(),
               this.currentAimDirectionWorld(),
               this.muzzleSpeed,
               this.dragCoefficient,
               this.gravity
            );
      } else {
         return null;
      }
   }

   protected void syncDebugTargetOrder() {
      if (this.debugTargetName.isBlank()) {
         if (this.isDebugOrder(this.currentOrder)) {
            this.clearCurrentOrder("debug_target_cleared");
         }
      } else {
         ExperimentalBigCannonControllerBlockEntity.ResolvedDebugTarget resolved = this.resolveDebugTarget(this.debugTargetName);
         if (resolved == null) {
            if (this.isDebugOrder(this.currentOrder)) {
               this.clearCurrentOrder("debug_target_missing");
            }
         } else {
            NavalBatteryOrder debugOrder = this.buildDebugOrder(resolved);
            if (this.isDebugOrder(this.currentOrder) && this.currentOrder.target().targetKey().equals(debugOrder.target().targetKey())) {
               this.currentOrder = debugOrder;
               if (!this.running()) {
                  this.setRunning(true);
               }
            } else {
               this.acceptCurrentOrder(debugOrder);
            }
         }
      }
   }

   @NotNull
   protected NavalBatteryOrder buildDebugOrder(@NotNull ExperimentalBigCannonControllerBlockEntity.ResolvedDebugTarget resolved) {
      long gameTick = this.level().m_46467_();
      Vector3d velocity = this.sampleDebugTargetVelocity(resolved.worldPosition(), gameTick);
      Vector3d position = new Vector3d(resolved.worldPosition());
      return new NavalBatteryOrder(
         "debug:" + this.debugTargetName,
         gameTick,
         new NavalTargetTrack(
            "debug:" + this.debugTargetName,
            gameTick,
            position,
            velocity,
            new Vector3d(),
            new AABBd(position.x() - 0.5, position.y() - 0.5, position.z() - 0.5, position.x() + 0.5, position.y() + 0.5, position.z() + 0.5)
         ),
         NavalEngagementMode.CONTINUOUS,
         NavalFireDiscipline.SUSTAINED,
         NavalAimPolicy.LEAD_CENTER,
         true,
         10,
         "debug_target"
      );
   }

   @NotNull
   protected Vector3d sampleDebugTargetVelocity(@NotNull Vector3dc position, long gameTick) {
      if (this.lastDebugTargetSampleTick != Long.MIN_VALUE && gameTick > this.lastDebugTargetSampleTick) {
         double deltaTicks = Math.max(1.0, (double)(gameTick - this.lastDebugTargetSampleTick));
         this.debugTargetVelocity.set(position).sub(this.lastDebugTargetPosition).mul(20.0 / deltaTicks);
         this.lastDebugTargetPosition.set(position);
         this.lastDebugTargetSampleTick = gameTick;
         return new Vector3d(this.debugTargetVelocity);
      } else {
         this.lastDebugTargetPosition.set(position);
         this.lastDebugTargetSampleTick = gameTick;
         return this.debugTargetVelocity.zero();
      }
   }

   @Nullable
   protected ExperimentalBigCannonControllerBlockEntity.ResolvedDebugTarget resolveDebugTarget(@NotNull String debugTargetName) {
      WorldBlockPos worldBlockPos = ControlCraftServer.CC_NETWORK.valid(new PeripheralKey(0L, debugTargetName));
      return worldBlockPos == null
         ? null
         : BlockEntityGetter.INSTANCE
            .getBlockEntityAt(worldBlockPos, PeripheralInterfaceBlockEntity.class)
            .<IPeripheral>map(PeripheralInterfaceBlockEntity::attachedPeripheral)
            .filter(SpinalyzerPeripheral.class::isInstance)
            .map(SpinalyzerPeripheral.class::cast)
            .<SpinalyzerBlockEntity>map(AbstractAttachedPeripheral::getTarget)
            .map(target -> new ExperimentalBigCannonControllerBlockEntity.ResolvedDebugTarget(target.position()))
            .orElse(null);
   }

   protected boolean isDebugOrder(@NotNull NavalBatteryOrder order) {
      return "debug_target".equals(order.sourceTag());
   }

   @NotNull
   protected NavalBatteryFeedback feedbackFromUpdate(@NotNull NavalAimTrackingUpdate update, @NotNull NavalAimQuery query) {
      Vector3d localTargetDirection = this.readSelf()
         .w2sTransform()
         .transformDirection(
            update.commandedSolution().isUsable() ? update.commandedSolution().aimDirectionWorld() : query.defaultInitialGuess(), new Vector3d()
         );
      double preferredBearing = Math.atan2(-localTargetDirection.x(), localTargetDirection.z());
      double preferredRange = query.relativeTargetPosition().length();

      NavalBatteryControlState state = switch (update.nextState().phase()) {
         case LOCKED -> this.currentOrder.fireDiscipline().holdsFire() ? NavalBatteryControlState.HOLDING_FIRE : NavalBatteryControlState.READY;
         case FINE_TRACK -> NavalBatteryControlState.TRACKING;
         case COARSE_TRACK -> this.safeYaw(this.currentAimYaw) ? NavalBatteryControlState.TRAINING : NavalBatteryControlState.OUT_OF_ARC;
         case FAILED -> NavalBatteryControlState.NO_SOLUTION;
         case IDLE -> NavalBatteryControlState.IDLE;
      };
      return new NavalBatteryFeedback(
         state,
         this.currentOrder.orderKey(),
         this.currentOrder.target().targetKey(),
         (int)Math.max(0.0, update.commandedSolution().timeToImpact() * 20.0),
         this.solutionConfidenceOf(update),
         preferredBearing,
         this.aimConfig.fireGateAngleRad(),
         Math.max(0.0, preferredRange - 30.0),
         preferredRange + 30.0,
         !this.safeYaw(this.currentAimYaw),
         this.currentOrder.fireDiscipline().holdsFire(),
         update.nextState().reason()
      );
   }

   protected double solutionConfidenceOf(@NotNull NavalAimTrackingUpdate update) {
      if (!update.commandedSolution().isUsable()) {
         return 0.0;
      } else {
         double angleFactor = 1.0 - Math.min(1.0, this.angleErrorTo(update.commandedSolution().aimDirectionWorld()) / Math.PI);
         double residualFactor = 1.0 / (1.0 + update.commandedSolution().spatialResidual());
         return Math.max(0.0, Math.min(1.0, angleFactor * residualFactor));
      }
   }

   protected double angleErrorTo(@NotNull Vector3dc directionWorld) {
      return this.currentAimDirectionWorld().angle(directionWorld);
   }

   @NotNull
   protected Vector3d currentAimDirectionWorld() {
      Vector3d worldDirection = this.readSelf().s2wTransform().transformDirection(this.currentAimDirectionModel(), new Vector3d());
      return worldDirection.lengthSquared() < 1.0E-8 ? new Vector3d(0.0, 0.0, 1.0) : worldDirection.normalize();
   }

   @NotNull
   protected Vector3d currentAimDirectionModel() {
      double yawRad = Math.toRadians(this.getYaw());
      double pitchRad = Math.toRadians(this.getPitch());
      double cosPitch = Math.cos(pitchRad);
      Vector3d shipDirection = new Vector3d(-Math.sin(yawRad) * cosPitch, Math.sin(pitchRad), Math.cos(yawRad) * cosPitch);
      return shipDirection.lengthSquared() < 1.0E-8 ? new Vector3d(0.0, 0.0, 1.0) : shipDirection.normalize();
   }

   @NotNull
   protected Vector3d cannonCenterPositionModel() {
      return this.positionModel().add(this.cannonCenterOffset, new Vector3d());
   }

   @NotNull
   protected Vector3d estimatedMuzzlePositionWorld() {
      Vector3d muzzlePositionModel = this.cannonCenterPositionModel().fma(Math.max(0.0, this.barrelLength), this.currentAimDirectionModel());
      return this.readSelf().s2wTransform().transformPosition(muzzlePositionModel, new Vector3d());
   }

   @NotNull
   protected NavalBatteryMountSnapshot mountSnapshot() {
      return new NavalBatteryMountSnapshot(
         this.cannonCenterPositionModel(),
         this.frontLocal(),
         this.upLocal(),
         Math.toRadians(this.getYaw()),
         Math.toRadians(this.getPitch()),
         Math.toRadians(-180.0),
         Math.toRadians(180.0),
         Math.toRadians(this.rangeDown),
         Math.toRadians(this.rangeUp),
         Math.toRadians(this.rotationSpeed() / 20.0),
         Math.toRadians(this.rotationSpeed() / 20.0)
      );
   }

   @NotNull
   protected NavalBatteryReadinessSnapshot readinessSnapshot() {
      int remain = 0;
      if (!this.inventory.m_8020_(0).m_41619_()) {
         remain++;
      }

      if (!this.inventory.m_8020_(1).m_41619_()) {
         remain++;
      }

      return new NavalBatteryReadinessSnapshot(remain, 2, 0, 0, (int)Math.max(0.0, this.getMaxReloadTime() * 20.0), this.canAutoControl());
   }

   @NotNull
   protected NavalWeaponBallistics ballistics() {
      return new NavalWeaponBallisticsProfile(
         NavalWeaponBallisticsType.DIRECT_GUN, this.muzzleSpeed, this.dragCoefficient, this.gravity, this.shootRange, 30.0, this.shootRange, false, true
      );
   }

   @NotNull
   protected NavalBatteryAutonomySnapshot autonomy() {
      return new NavalBatteryAutonomySnapshot(NavalBatteryAutonomyLevel.AUTO_FIRE, NavalBatteryAutonomyLevel.AUTO_FIRE, true, true, true);
   }

   protected void clearCurrentOrder(@NotNull String reason) {
      this.currentOrder = NavalBatteryOrder.idle();
      this.currentFeedback = NavalBatteryFeedback.cleared(reason);
      this.aimTrackingState = NavalAimTrackingState.idle();
      this.setRunning(false);
   }

   protected boolean acceptCurrentOrder(@NotNull NavalBatteryOrder order) {
      this.currentOrder = order;
      this.currentFeedback = NavalBatteryFeedback.cleared("order_accepted");
      this.aimTrackingState = NavalAimTrackingState.idle();
      this.setRunning(true);
      return true;
   }

   protected void scheduleReload() {
      ItemStack slot0 = this.inventory.m_8020_(0);
      ItemStack slot1 = this.inventory.m_8020_(1);
      if (!slot0.m_41619_()) {
         this.reloadCannon(slot0.m_41777_());
      }

      if (!slot1.m_41619_()) {
         this.reloadCannon(slot1.m_41777_());
      }
   }

   @Override
   public void triggerFire() {
      this.scheduleReload();
      super.triggerFire();
   }

   protected double degreeOffset() {
      return switch (this.getDirection()) {
         case NORTH -> 180.0;
         case SOUTH -> 0.0;
         case WEST -> 90.0;
         case EAST -> 270.0;
         default -> throw new IllegalArgumentException("unsupported direction");
      };
   }

   protected boolean safeYaw(double yaw) {
      double phi = this.degreeOffset();
      double arg1 = Math.toRadians(yaw - (phi - this.rangeLeft));
      double arg2 = Math.toRadians(yaw - (phi + this.rangeRight));
      double arg3 = Math.toRadians(yaw - phi);
      double arg4 = Math.toRadians(yaw - (phi - this.rangeLockLeft));
      double arg5 = Math.toRadians(yaw - (phi + this.rangeLockRight));
      double sinAxis = Math.sin(arg3);
      return sinAxis < 0.0 && Math.sin(arg1) > 0.0 && Math.sin(arg4) < 0.0 || sinAxis > 0.0 && Math.sin(arg2) < 0.0 && Math.sin(arg5) > 0.0;
   }

   protected static double clampYaw(double yaw) {
      return yaw < 0.0 ? yaw + 360.0 : (yaw > 360.0 ? yaw - 360.0 : yaw);
   }

   public static double rangedReloadTimeDist(double innerRange, double outerRange, double range, double minReloadTime, double maxReloadTime) {
      if (range < innerRange) {
         return minReloadTime;
      } else if (range < outerRange) {
         double factor = (range - innerRange) / Math.max(1.0E-6, outerRange - innerRange);
         return MathUtils.lerp(factor, minReloadTime, maxReloadTime);
      } else {
         return maxReloadTime;
      }
   }

   public void setInventory(CompoundTag inventoryTag) {
      this.inventory.deserializeNBT(inventoryTag);
   }

   public CompoundTag getInventory() {
      return this.inventory.serializeNBT();
   }

   public void insertItem(ItemStack stack, int slot) {
      this.inventory.setStackInSlot(slot, stack);
   }

   public void clearItem(int slot) {
      this.inventory.setStackInSlot(slot, ItemStack.f_41583_);
   }

   public double shootRange() {
      return this.shootRange;
   }

   public void setShootRange(double shootRange) {
      this.shootRange = shootRange;
   }

   public double rangeLeft() {
      return this.rangeLeft;
   }

   public void setRangeLeft(double rangeLeft) {
      this.rangeLeft = rangeLeft;
   }

   public double rangeRight() {
      return this.rangeRight;
   }

   public void setRangeRight(double rangeRight) {
      this.rangeRight = rangeRight;
   }

   public double rangeLockLeft() {
      return this.rangeLockLeft;
   }

   public void setRangeLockLeft(double rangeLockLeft) {
      this.rangeLockLeft = rangeLockLeft;
   }

   public double rangeLockRight() {
      return this.rangeLockRight;
   }

   public void setRangeLockRight(double rangeLockRight) {
      this.rangeLockRight = rangeLockRight;
   }

   public double rangeUp() {
      return this.rangeUp;
   }

   public void setRangeUp(double rangeUp) {
      this.rangeUp = rangeUp;
   }

   public double rangeDown() {
      return this.rangeDown;
   }

   public void setRangeDown(double rangeDown) {
      this.rangeDown = rangeDown;
   }

   public double getAimYOffset() {
      return this.aimYOffset;
   }

   public void setAimYOffset(double aimYOffset) {
      this.aimYOffset = aimYOffset;
   }

   public String debugTargetName() {
      return this.debugTargetName;
   }

   public void setDebugTargetName(String debugTargetName) {
      String normalized = debugTargetName == null ? "" : debugTargetName.trim();
      if (!this.debugTargetName.equals(normalized)) {
         this.debugTargetName = normalized;
         this.debugTargetVelocity.zero();
         this.lastDebugTargetPosition.zero();
         this.lastDebugTargetSampleTick = Long.MIN_VALUE;
         if (normalized.isBlank() && this.isDebugOrder(this.currentOrder)) {
            this.clearCurrentOrder("debug_target_cleared");
         }
      }
   }

   public FireMode mode() {
      return this.fireMode;
   }

   public void setMode(FireMode fireMode) {
      this.fireMode = fireMode;
   }

   public double getGravity() {
      return this.gravity;
   }

   public void setGravity(double gravity) {
      this.gravity = gravity;
   }

   public double getCharge() {
      return this.muzzleSpeed / 40.0;
   }

   public void setCharge(double charge) {
      this.muzzleSpeed = Math.max(0.0, charge * 40.0);
   }

   public double getCd() {
      return this.dragCoefficient;
   }

   public void setCd(double cd) {
      this.dragCoefficient = cd > 0.5 ? Math.max(0.0, 1.0 - cd) : Math.max(0.0, cd);
   }

   public Vector3d cannonCenterOffset() {
      return new Vector3d(this.cannonCenterOffset);
   }

   public void setCannonCenterOffset(Vector3d cannonCenterOffset) {
      this.cannonCenterOffset.set(cannonCenterOffset == null ? new Vector3d() : cannonCenterOffset);
   }

   public double barrelLength() {
      return this.barrelLength;
   }

   public void setBarrelLength(double barrelLength) {
      this.barrelLength = Math.max(0.0, barrelLength);
   }

   public void setBaseReloadTime(double baseReloadTime) {
      this.baseReloadTime = baseReloadTime;
   }

   public double baseReloadTime() {
      return this.baseReloadTime;
   }

   public void setMaxReloadTime(double maxReloadTime) {
      this.maxReloadTime = maxReloadTime;
   }

   public double maxReloadTime() {
      return this.maxReloadTime;
   }

   public void setMaxReloadDistance(double maxReloadDistance) {
      this.maxReloadDistance = maxReloadDistance;
   }

   public double maxReloadDistance() {
      return this.maxReloadDistance;
   }

   public void setMinReloadDistance(double minReloadDistance) {
      this.minReloadDistance = minReloadDistance;
   }

   public double minReloadDistance() {
      return this.minReloadDistance;
   }

   public void setSigma(double sigma) {
      this.sigma = sigma;
   }

   public double sigma() {
      return this.sigma;
   }

   public void setSpreadCoefficient(double spreadCoefficient) {
      this.spreadCoefficient = spreadCoefficient;
   }

   public double spreadCoefficient() {
      return this.spreadCoefficient;
   }

   public void setSpreadConstant(double spreadConstant) {
      this.spreadConstant = spreadConstant;
   }

   public double spreadConstant() {
      return this.spreadConstant;
   }

   public ReloadMode getReloadMode() {
      return this.reloadMode;
   }

   public void setReloadMode(ReloadMode reloadMode) {
      this.reloadMode = reloadMode;
   }

   protected final class Controller implements NavalBatteryController {
      @NotNull
      @Override
      public NavalBatteryId id() {
         return ExperimentalBigCannonControllerBlockEntity.this.id();
      }

      @NotNull
      @Override
      public NavalBatteryOrder currentOrder() {
         return ExperimentalBigCannonControllerBlockEntity.this.currentOrder;
      }

      @NotNull
      @Override
      public NavalBatteryFeedback feedback() {
         return ExperimentalBigCannonControllerBlockEntity.this.currentFeedback;
      }

      @Override
      public boolean acceptOrder(@NotNull NavalBatteryOrder order) {
         return !order.isIdle() && !order.target().isEmpty() && ExperimentalBigCannonControllerBlockEntity.this.canAutoControl()
            ? ExperimentalBigCannonControllerBlockEntity.this.acceptCurrentOrder(order)
            : false;
      }

      @Override
      public void clearOrder(@NotNull String reason) {
         ExperimentalBigCannonControllerBlockEntity.this.clearCurrentOrder(reason);
      }
   }

   protected static record ResolvedDebugTarget(Vector3d worldPosition) {
   }
}
