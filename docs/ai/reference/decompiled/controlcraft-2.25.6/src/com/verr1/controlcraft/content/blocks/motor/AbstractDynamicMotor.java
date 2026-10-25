package com.verr1.controlcraft.content.blocks.motor;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.cctweaked.peripheral.DynamicMotorPeripheral;
import com.verr1.controlcraft.content.create.DMotorKineticPeripheral;
import com.verr1.controlcraft.content.valkyrienskies.attachments.DynamicMotorForceInducer;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.api.delegate.IControllerProvider;
import com.verr1.controlcraft.foundation.api.delegate.IKineticDevice;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MotorPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.control.DynamicController;
import com.verr1.controlcraft.foundation.data.logical.LogicalDynamicMotor;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.CheatMode;
import com.verr1.controlcraft.foundation.type.descriptive.LockMode;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.joml.AxisAngle4d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;

public abstract class AbstractDynamicMotor
   extends AbstractMotor
   implements IHaveGoggleInformation,
   IControllerProvider,
   IReceiver,
   IPacketHandler,
   IKineticDevice,
   IPlant {
   public SynchronizedField<Double> controlTorque = new SynchronizedField<>(0.0);
   private final DynamicController controller = new DynamicController().withPID(DEFAULT_VELOCITY_MODE_PARAMS);
   private boolean isLocked = false;
   private final DirectReceiver receiver = new DirectReceiver();
   private final MotorPlant plant = new MotorPlant(this);
   private double speedLimit = 10.0;
   protected TargetMode targetMode = TargetMode.VELOCITY;
   protected LockMode lockMode = LockMode.OFF;
   protected CheatMode cheatMode = CheatMode.NONE;
   protected boolean reverseCreateInput = false;
   private DynamicMotorPeripheral peripheral;
   private LazyOptional<IPeripheral> peripheralCap;
   private final DMotorKineticPeripheral kineticPeripheral = new DMotorKineticPeripheral(this);
   private int lockNextSign = 0;

   @NotNull
   public MotorPlant plant() {
      return this.plant;
   }

   @Override
   public DirectReceiver receiver() {
      return this.receiver;
   }

   public void setTargetAccordingly(double target) {
      switch (this.targetMode) {
         case POSITION:
            this.controller.setTarget(MathUtils.radianReset(target));
            break;
         case VELOCITY:
            this.controller.setTarget(target);
      }
   }

   public void setLockMode(LockMode lockMode) {
      this.lockMode = lockMode;
      if (lockMode == LockMode.OFF) {
         this.tryUnlock();
      }
   }

   public void setCheatMode(CheatMode cheatMode) {
      this.cheatMode = cheatMode;
   }

   public void setReverseCreateInput(boolean reverseCreateInput) {
      this.reverseCreateInput = reverseCreateInput;
   }

   public TargetMode getTargetMode() {
      return this.targetMode;
   }

   public LockMode getLockMode() {
      return this.lockMode;
   }

   public CheatMode getCheatMode() {
      return this.cheatMode;
   }

   public double getTarget() {
      return this.controller.getTarget();
   }

   public boolean isLocked() {
      return this.isLocked;
   }

   public double speedLimit() {
      return this.speedLimit;
   }

   public void setSpeedLimit(double speedLimit) {
      this.speedLimit = Math.max(speedLimit, 2.0);
   }

   public void setTargetMode(TargetMode targetMode) {
      this.targetMode = targetMode;
   }

   public DMotorKineticPeripheral peripheral() {
      return this.kineticPeripheral;
   }

   @NotNull
   public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
      if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
         if (this.peripheral == null) {
            this.peripheral = new DynamicMotorPeripheral(this);
         }

         if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
            this.peripheralCap = LazyOptional.of(() -> this.peripheral);
         }

         return this.peripheralCap.cast();
      } else {
         return super.getCapability(cap, side);
      }
   }

   @Override
   public String receiverName() {
      return "motor";
   }

   public void tryLock() {
      if (!this.isLocked) {
         this.isLocked = true;
         this.lock();
      }
   }

   private void lockIfRequested() {
      if (this.lockNextSign == 1) {
         this.tryLock();
      }

      if (this.lockNextSign == -1) {
         this.tryUnlock();
      }

      this.lockNextSign = 0;
   }

   public void lockAsync(boolean toLock) {
      if (toLock) {
         this.lockNextSign = 1;
      } else {
         this.lockNextSign = -1;
      }
   }

   public void tryLock(boolean toLock) {
      if (toLock) {
         this.tryLock();
      } else {
         this.tryUnlock();
      }
   }

   private void lock() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (!this.noCompanionShip() && !this.context.isDirty()) {
            Quaterniondc q_self = new Quaterniond(VSMathUtils.getQuaternionOfPlacement(this.getServoDirection()))
               .mul(new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond())
               .normalize();
            double AngleFix = VSMathUtils.getDumbFixOfLockMode(this.getServoDirection(), this.getCompanionShipAlign());
            Quaterniondc q_comp = new Quaterniond()
               .rotateAxis(AngleFix - this.getServoAngle(), this.getCompanionShipAlignJOML())
               .mul(VSMathUtils.getQuaternionOfPlacement(this.getCompanionShipAlign().m_122424_()))
               .mul(new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond())
               .normalize();
            Vector3dc v_own = q_self.transform(new Vector3d(0.0, 1.0, 0.0));
            Vector3dc v_cmp = q_comp.transform(new Vector3d(0.0, 1.0, 0.0));
            VSAttachmentConstraint fixed = new VSAttachmentConstraint(
               this.getShipOrGroundID(),
               this.getCompanionShipID(),
               1.0E-20,
               this.context.self().getPos().add(v_own, new Vector3d()),
               this.context.comp().getPos().add(v_cmp, new Vector3d()),
               1.0E20,
               0.0
            );
            this.overrideConstraint("fix", fixed);
            this.isLocked = true;
            this.m_6596_();
         }
      }
   }

   public void tryUnlock() {
      if (this.isLocked) {
         this.isLocked = false;
         this.unlock();
      }
   }

   private void unlock() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.removeConstraint("fix");
         this.isLocked = false;
         this.m_6596_();
      }
   }

   @Nullable
   public LogicalDynamicMotor getLogicalMotor() {
      return this.noCompanionShip()
         ? null
         : new LogicalDynamicMotor(
            this.getShipOrGroundID(),
            this.getCompanionShipID(),
            WorldBlockPos.of(this.f_58857_, this.m_58899_()),
            this.getServoDirection(),
            this.getCompanionShipAlign(),
            this.targetMode == TargetMode.POSITION,
            !this.cheatMode.shouldNoRepulse(),
            this.cheatMode.shouldEliminateGravity(),
            !this.isLocked(),
            this.controlTorque.read(),
            this.speedLimit(),
            this.getController(),
            this::setCachedServoAngle,
            this::setCachedServoAngularVelocity
         );
   }

   public void syncAttachInducer() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         Optional.ofNullable(this.getCompanionServerShip())
            .map(DynamicMotorForceInducer::getOrCreate)
            .ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalMotor));
      }
   }

   @Override
   public void tickServer() {
      super.tickServer();
      this.syncAttachInducer();
      this.lockCheck();
      this.lockIfRequested();
      this.kineticPeripheral.tick();
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.validateJoint();
   }

   public void lockCheck() {
      if (this.lockMode == LockMode.ON) {
         if (this.targetMode == TargetMode.POSITION) {
            double compliance = this.isLocked() ? 0.005 : 0.001;
            if (Math.abs(this.getServoAngle() - this.getTarget()) < compliance) {
               this.tryLock();
            } else {
               this.tryUnlock();
            }
         }

         if (this.targetMode == TargetMode.VELOCITY) {
            if (Math.abs(this.getTarget()) < 0.001) {
               this.tryLock();
            } else {
               this.tryUnlock();
            }
         }
      }
   }

   @Override
   public DynamicController getController() {
      return this.controller;
   }

   public void setOutputTorque(double torque) {
      this.controlTorque.write(torque);
   }

   public double getOutputTorque() {
      return this.controlTorque.read();
   }

   @Override
   public void destroyConstraints() {
      super.destroyConstraints();
      this.removeConstraint("fix");
      this.controlTorque.write(0.0);
   }

   public void setMode(boolean adjustAngle) {
      this.targetMode = adjustAngle ? TargetMode.POSITION : TargetMode.VELOCITY;
      this.m_6596_();
   }

   public void toggleMode() {
      this.setMode(this.targetMode != TargetMode.POSITION);
   }

   public AbstractDynamicMotor(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerConstraintKey("fix");
      this.buildRegistry(SharedKeys.CHEAT_MODE)
         .withBasic(SerializePort.of(this::getCheatMode, this::setCheatMode, SerializeUtils.ofEnum(CheatMode.class)))
         .withClient(ClientBuffer.ofEnum(CheatMode.class))
         .register();
      this.buildRegistry(SharedKeys.TARGET_MODE)
         .withBasic(SerializePort.of(this::getTargetMode, this::setTargetMode, SerializeUtils.ofEnum(TargetMode.class)))
         .withClient(ClientBuffer.ofEnum(TargetMode.class))
         .register();
      this.buildRegistry(SharedKeys.LOCK_MODE)
         .withBasic(SerializePort.of(this::getLockMode, this::setLockMode, SerializeUtils.ofEnum(LockMode.class)))
         .withClient(ClientBuffer.ofEnum(LockMode.class))
         .register();
      this.buildRegistry(SharedKeys.IS_LOCKED)
         .withBasic(SerializePort.of(this::isLocked, bl -> this.isLocked = bl, SerializeUtils.BOOLEAN))
         .withClient(ClientBuffer.BOOLEAN.get())
         .register();
      this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> {
         this.receiver().deserialize(t);
         this.queueUpdate(new NetworkKey[]{FIELD});
      })).withClient(new ClientBuffer<>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
      this.buildRegistry(SharedKeys.SPEED_LIMIT)
         .withBasic(SerializePort.of(this::speedLimit, this::setSpeedLimit, SerializeUtils.DOUBLE))
         .withClient(ClientBuffer.DOUBLE.get())
         .register();
      this.buildRegistry(SharedKeys.CONTROLLER).withBasic(CompoundTagPort.of(() -> this.getController().serialize(), tag -> {
         this.getController().deserialize(tag);
         this.queueUpdate(new NetworkKey[]{SharedKeys.CONTROLLER});
      })).withClient(new ClientBuffer<>(SerializeUtils.UNIT, CompoundTag.class)).register();
      this.buildRegistry(SharedKeys.TARGET)
         .withBasic(SerializePort.of(this::getTarget, this::setTargetAccordingly, SerializeUtils.DOUBLE))
         .withClient(new ClientBuffer<>(SerializeUtils.DOUBLE, Double.class))
         .register();
      this.buildRegistry(SharedKeys.VALUE).withBasic(SerializePort.of(() -> this.getController().getValue(), $ -> {
      }, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<>(SerializeUtils.DOUBLE, Double.class)).runtimeOnly().register();
      this.buildRegistry(SharedKeys.PLACE_HOLDER).withBasic(CompoundTagPort.of(CompoundTag::new, $ -> {
         if (this.targetMode == TargetMode.VELOCITY) {
            this.getController().setTarget(0.0);
         }
      })).register();
      this.panel().registerUnit(SharedKeys.LOCK, this::tryLock);
      this.panel().registerUnit(SharedKeys.UNLOCK, this::tryUnlock);
      this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::destroyConstraints);
      this.receiver()
         .register(
            new NumericField(this::getOutputTorque, this::setOutputTorque, "torque"),
            new DirectReceiver.InitContext(SlotType.TORQUE, Couple.create(0.0, 1000.0)),
            2
         )
         .register(
            new NumericField(this::getTarget, this::setTargetAccordingly, "deploy"),
            new DirectReceiver.InitContext(SlotType.TARGET, Couple.create(0.0, Math.PI / 2)),
            6
         )
         .register(new NumericField(() -> this.isLocked() ? 1.0 : 0.0, t -> {
            if (t > 0.001) {
               this.tryLock();
            } else {
               this.tryUnlock();
            }
         }, "locked"), new DirectReceiver.InitContext(SlotType.IS_LOCKED, Couple.create(0.0, 1.0)), 2);
   }

   @Override
   public void setStartingAngleOfCompanionShip() {
      Ship asm = this.getCompanionServerShip();
      Ship own = this.getShipOn();
      if (asm != null) {
         if (this.targetMode == TargetMode.POSITION) {
            double startAngle = VSMathUtils.get_yc2xc(own, asm, this.getServoDirection(), this.getCompanionShipAlign());
            this.getController().setTarget(startAngle);
         }
      }
   }

   @OnlyIn(Dist.CLIENT)
   public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
      return this.receiver().makeToolTip(tooltip, isPlayerSneaking);
   }
}
