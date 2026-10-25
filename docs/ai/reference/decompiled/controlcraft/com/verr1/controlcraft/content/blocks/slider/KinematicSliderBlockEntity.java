/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 */
package com.verr1.controlcraft.content.blocks.slider;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.slider.AbstractSlider;
import com.verr1.controlcraft.content.create.KSliderKineticPeripheral;
import com.verr1.controlcraft.content.gui.layouts.api.IKinematicUIDevice;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.api.delegate.IKineticDevice;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.KinematicPlant;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.control.KinematicController;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public class KinematicSliderBlockEntity
extends AbstractSlider
implements IReceiver,
IPacketHandler,
IKinematicUIDevice,
IKineticDevice,
IPlant {
    protected KinematicController controller = new KinematicController();
    protected double compliance = -5.0;
    protected TargetMode mode = TargetMode.VELOCITY;
    protected double targetOfLastAppliedConstraint = 114514.0;
    private final DirectReceiver receiver = new DirectReceiver();
    protected double lerpSpeed = 5.0;
    private final KSliderKineticPeripheral kineticPeripheral = new KSliderKineticPeripheral(this);
    private KinematicPlant plant = new KinematicPlant(KinematicPlant.KinematicDevice.of(this));

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @Override
    public IKineticPeripheral peripheral() {
        return this.kineticPeripheral;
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
    }

    @Override
    public KinematicController getController() {
        return this.controller;
    }

    public double getLerpSpeed() {
        return this.lerpSpeed;
    }

    public void setLerpSpeed(double lerpSpeed) {
        this.lerpSpeed = lerpSpeed;
    }

    @Override
    public String receiverName() {
        return "constraint_slider";
    }

    public void setMode(boolean isAdjustingAngle) {
        this.mode = isAdjustingAngle ? TargetMode.POSITION : TargetMode.VELOCITY;
    }

    public KinematicSliderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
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
        this.receiver().register(new NumericField(() -> this.getController().getTarget(), t -> this.getController().setControlTarget((double)t), "deploy"), new DirectReceiver.InitContext(SlotType.TARGET, (Couple<Double>)Couple.create((Object)0.0, (Object)32.0)), 6);
    }

    @Override
    @NotNull
    public Direction getSlideDirection() {
        return this.getDirection();
    }

    private void tickTarget() {
        if (this.mode == TargetMode.VELOCITY) {
            this.controller.updateTargetLinear(0.05, 0.0, this.MAX_SLIDE_DISTANCE);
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
        LoadedServerShip compShip = this.getCompanionServerShip();
        if (compShip == null) {
            return;
        }
        long selfId = this.getShipOrGroundID();
        long compId = compShip.getId();
        Vector3d sliDir = ValkyrienSkies.set(new Vector3d(), this.getSlideDirection().m_122436_());
        VSAttachmentConstraint fixed = new VSAttachmentConstraint(selfId, compId, 1.0E-20, (Vector3dc)this.context.self().getPos().fma(this.getController().getTarget(), (Vector3dc)sliDir, new Vector3d()), this.context.comp().getPos(), 1.0E20, 0.0);
        this.overrideConstraint("control", (VSConstraint)fixed);
        this.targetOfLastAppliedConstraint = this.controller.getTarget();
    }

    @Override
    public void destroyConstraints() {
        super.destroyConstraints();
        this.removeConstraint("control");
    }

    @Override
    public void bruteDirectionalConnectWith(BlockPos bp_comp, Direction align_comp, Direction forward_comp) {
        super.bruteDirectionalConnectWith(bp_comp, align_comp, forward_comp);
    }

    @Override
    public void assemble() {
        super.assemble();
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.syncForNear(true, FIELD);
        this.tickConstraint();
        this.kineticPeripheral.tick();
    }

    public void displayScreen(ServerPlayer player) {
        double t = this.getController().getControlTarget();
        double v = this.getSlideDistance();
        double l = this.getLerpSpeed();
        double c = this.getCompliance();
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(t).withDouble(v).withDouble(l).withDouble(c).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }
}

