/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.AxisAngle4d
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 */
package com.verr1.controlcraft.content.blocks.motor;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.motor.AbstractMotor;
import com.verr1.controlcraft.content.cctweaked.peripheral.KinematicMotorPeripheral;
import com.verr1.controlcraft.content.create.KMotorKineticPeripheral;
import com.verr1.controlcraft.content.gui.layouts.api.IKinematicUIDevice;
import com.verr1.controlcraft.content.valkyrienskies.controls.InducerControls;
import com.verr1.controlcraft.content.valkyrienskies.transform.KinematicMotorTransformProvider;
import com.verr1.controlcraft.content.valkyrienskies.transform.LerpedTransformProvider;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.api.delegate.IKineticDevice;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.KinematicPlant;
import com.verr1.controlcraft.foundation.data.GroundBodyShip;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.control.KinematicController;
import com.verr1.controlcraft.foundation.data.logical.LogicalKinematicMotor;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.vsapi.PhysPose;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public abstract class AbstractKinematicMotor
extends AbstractMotor
implements IReceiver,
IPacketHandler,
IKinematicUIDevice,
IKineticDevice,
IPlant {
    protected KinematicController controller = new KinematicController();
    protected double compliance = -5.0;
    protected TargetMode mode = TargetMode.VELOCITY;
    protected boolean USE_CONSTRAINT_SPAMMING = true;
    protected double targetOfLastAppliedConstraint = 114514.0;
    private final DirectReceiver receiver = new DirectReceiver();
    private KinematicMotorPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private final KMotorKineticPeripheral kineticPeripheral = new KMotorKineticPeripheral(this);
    private KinematicPlant plant = new KinematicPlant(KinematicPlant.KinematicDevice.of(this));

    @Override
    public IKineticPeripheral peripheral() {
        return this.kineticPeripheral;
    }

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new KinematicMotorPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }

    @Override
    public void setCompliance(double compliance) {
        this.compliance = compliance;
        this.m_6596_();
    }

    @Override
    public double getCompliance() {
        return this.compliance;
    }

    @Override
    public TargetMode getTargetMode() {
        return this.mode;
    }

    @Override
    public void setTargetMode(TargetMode mode) {
        this.mode = mode;
        this.m_6596_();
    }

    @Override
    public KinematicController getController() {
        return this.controller;
    }

    @Override
    public String receiverName() {
        return "constraint_motor";
    }

    public void setMode(boolean isAdjustingAngle) {
        this.mode = isAdjustingAngle ? TargetMode.POSITION : TargetMode.VELOCITY;
        this.m_6596_();
    }

    public AbstractKinematicMotor(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.registerConstraintKey("control");
        this.buildRegistry(SharedKeys.COMPLIANCE).withBasic(SerializePort.of(this::getCompliance, this::setCompliance, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(SharedKeys.TARGET_MODE).withBasic(SerializePort.of(this::getTargetMode, this::setTargetMode, SerializeUtils.ofEnum(TargetMode.class))).withClient(ClientBuffer.ofEnum(TargetMode.class)).register();
        this.buildRegistry(SharedKeys.CONNECT_CONTEXT).withBasic(SerializePort.of(() -> this.context, ctx -> {
            this.context = ctx;
        }, SerializeUtils.CONNECT_CONTEXT)).register();
        this.buildRegistry(SharedKeys.TARGET).withBasic(SerializePort.of(() -> this.getController().getControlTarget(), t -> this.getController().setControlTarget((double)t), SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(SharedKeys.VALUE).withBasic(SerializePort.of(() -> this.getController().getTarget(), $ -> {}, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(SharedKeys.PLACE_HOLDER).withBasic(CompoundTagPort.of(CompoundTag::new, $ -> {
            if (this.getTargetMode() == TargetMode.VELOCITY) {
                this.getController().setTarget(0.0);
            }
        })).register();
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.receiver().register(new NumericField(() -> this.getController().getTarget(), t -> this.getController().setControlTarget((double)t), "deploy"), new DirectReceiver.InitContext(SlotType.TARGET, (Couple<Double>)Couple.create((Object)(-Math.PI), (Object)Math.PI)), 6);
    }

    private void tickTarget() {
        if (this.mode == TargetMode.VELOCITY) {
            this.controller.updateTargetAngular(0.05);
        } else {
            this.controller.updateForcedTarget();
        }
    }

    private void tickConstraint() {
        this.tickTarget();
        if (Math.abs(this.targetOfLastAppliedConstraint - this.controller.getTarget()) < Math.pow(10.0, this.compliance) + 1.0E-6) {
            return;
        }
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        long compID = Optional.ofNullable(this.getCompanionServerShip()).map(Ship::getId).orElse(-1L);
        if (compID == -1L) {
            return;
        }
        Quaterniond q_self = new Quaterniond((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(this.getServoDirection())).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond()).normalize();
        double AngleFix = VSMathUtils.getDumbFixOfLockMode(this.getServoDirection(), this.getCompanionShipAlign());
        Quaterniond q_comp = new Quaterniond().rotateAxis(AngleFix - this.getController().getTarget(), (Vector3dc)this.getCompanionShipAlignJOML()).mul((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(this.getCompanionShipAlign().m_122424_())).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond()).normalize();
        Vector3d v_own = q_self.transform(new Vector3d(0.0, 1.0, 0.0));
        Vector3d v_cmp = q_comp.transform(new Vector3d(0.0, 1.0, 0.0));
        VSAttachmentConstraint fixed = new VSAttachmentConstraint(this.getShipOrGroundID(), this.getCompanionShipID(), 1.0E-20, (Vector3dc)this.context.self().getPos().add((Vector3dc)v_own, new Vector3d()), (Vector3dc)this.context.comp().getPos().add((Vector3dc)v_cmp, new Vector3d()), 1.0E20, 0.0);
        this.overrideConstraint("control", (VSConstraint)fixed);
        this.targetOfLastAppliedConstraint = this.controller.getTarget();
    }

    @Override
    public void destroyConstraints() {
        this.clearCompanionShipInfo();
        super.destroyConstraints();
        this.destroyConstraintForMode();
    }

    private void destroyConstraintForMode() {
        this.removeConstraint("revolute");
        this.removeConstraint("attach_1");
        this.removeConstraint("attach_2");
        this.removeConstraint("control");
    }

    @Override
    public void setStartingAngleOfCompanionShip() {
        LoadedServerShip asm = this.getCompanionServerShip();
        Ship own = this.getShipOn();
        if (asm == null) {
            return;
        }
        double target = VSMathUtils.get_yc2xc(own, (Ship)asm, this.getServoDirection(), this.getCompanionShipAlign());
        this.controller.setTarget(target);
    }

    @Nullable
    public PhysPose tickPose() {
        LoadedServerShip compShip = this.getCompanionServerShip();
        LogicalKinematicMotor motor = this.getLogicalMotor();
        Ship selfShip = this.getShipOn();
        if (compShip == null || motor == null) {
            return null;
        }
        return InducerControls.kinematicMotorTickControls(motor, Optional.ofNullable(selfShip).orElse(new GroundBodyShip()), (ServerShip)compShip);
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.syncForNear(true, FIELD);
        this.tickConstraint();
        this.setHasCollision(false);
        this.kineticPeripheral.tick();
    }

    @Override
    public void tickClient() {
        super.tickClient();
    }

    public void syncAttachTransformProviderClient() {
        if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getCompanionClientShip()).ifPresent(LerpedTransformProvider::replaceOrCreate);
    }

    public void syncAttachTransformProviderServer() {
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getCompanionServerShip()).map(KinematicMotorTransformProvider::replaceOrCreate).ifPresent(prov -> Optional.ofNullable(this.tickPose()).ifPresent(prov::set));
    }

    @Nullable
    public LogicalKinematicMotor getLogicalMotor() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return null;
        }
        if (this.noCompanionShip() || this.context.isDirty()) {
            return null;
        }
        return new LogicalKinematicMotor(this.getShipOrGroundID(), this.getCompanionShipID(), this.context, this.getTargetMode() == TargetMode.POSITION, this.getServoDirection(), this.getCompanionShipAlign(), this.controller);
    }
}

