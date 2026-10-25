/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation
 *  com.simibubi.create.foundation.utility.Couple
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  net.minecraftforge.network.NetworkEvent$Context
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 */
package com.verr1.controlcraft.content.blocks.slider;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.slider.AbstractSlider;
import com.verr1.controlcraft.content.cctweaked.peripheral.SliderPeripheral;
import com.verr1.controlcraft.content.create.DSliderKineticPeripheral;
import com.verr1.controlcraft.content.valkyrienskies.attachments.DynamicSliderForceInducer;
import com.verr1.controlcraft.foundation.api.IKineticPeripheral;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.api.delegate.IControllerProvider;
import com.verr1.controlcraft.foundation.api.delegate.IKineticDevice;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.SliderPlant;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.control.DynamicController;
import com.verr1.controlcraft.foundation.data.control.PID;
import com.verr1.controlcraft.foundation.data.logical.LogicalSlider;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.descriptive.CheatMode;
import com.verr1.controlcraft.foundation.type.descriptive.LockMode;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.SerializeUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public class DynamicSliderBlockEntity
extends AbstractSlider
implements IControllerProvider,
IHaveGoggleInformation,
IReceiver,
IPacketHandler,
IKineticDevice,
IPlant {
    public SynchronizedField<Double> controlForce = new SynchronizedField<Double>(0.0);
    private final SliderPlant plant;
    private boolean isLocked = false;
    private final DynamicController controller = new DynamicController().withPID(DEFAULT_POSITION_MODE_PARAMS);
    private final DirectReceiver receiver = new DirectReceiver();
    private TargetMode targetMode = TargetMode.POSITION;
    private LockMode lockMode = LockMode.OFF;
    private CheatMode cheatMode = CheatMode.NONE;
    private int lockNextSign = 0;
    private SliderPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private final DSliderKineticPeripheral kineticPeripheral = new DSliderKineticPeripheral(this);

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new SliderPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public DynamicController getController() {
        return this.controller;
    }

    public double getTarget() {
        return this.controller.getTarget();
    }

    public void setTarget(double target) {
        this.controller.setTarget(target);
    }

    public LockMode getLockMode() {
        return this.lockMode;
    }

    public void setLockMode(LockMode lockMode) {
        this.lockMode = lockMode;
    }

    public CheatMode getCheatMode() {
        return this.cheatMode;
    }

    public void setCheatMode(CheatMode cheatMode) {
        this.cheatMode = cheatMode;
    }

    public void setTargetMode(TargetMode targetMode) {
        if (this.targetMode == targetMode) {
            return;
        }
        this.targetMode = targetMode;
        Runnable task = () -> {
            if (targetMode == TargetMode.POSITION) {
                this.controller.PID(DEFAULT_POSITION_MODE_PARAMS);
            }
            if (targetMode == TargetMode.VELOCITY) {
                this.controller.PID(DEFAULT_VELOCITY_MODE_PARAMS);
            }
        };
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        ControlCraftServer.SERVER_EXECUTOR.executeLater(task, 1);
        this.m_6596_();
    }

    public TargetMode getTargetMode() {
        return this.targetMode;
    }

    public void setModeBoolean(boolean adjustingPosition) {
        TargetMode targetMode = this.targetMode = adjustingPosition ? TargetMode.POSITION : TargetMode.VELOCITY;
        if (adjustingPosition) {
            this.getController().PID(IControllerProvider.DEFAULT_POSITION_MODE_PARAMS);
        } else {
            this.getController().PID(IControllerProvider.DEFAULT_VELOCITY_MODE_PARAMS);
        }
    }

    public void toggleMode() {
        this.setModeBoolean(this.targetMode != TargetMode.POSITION);
    }

    public void setLockMode(boolean softLockMode) {
        this.lockMode = softLockMode ? LockMode.ON : LockMode.OFF;
        this.m_6596_();
    }

    public void setCheatMode(boolean cheatMode) {
        this.cheatMode = cheatMode ? CheatMode.NO_REPULSE : CheatMode.NONE;
        this.m_6596_();
    }

    public void lockAsync(boolean toLock) {
        this.lockNextSign = toLock ? 1 : 0;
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

    public void tryLock(boolean toLock) {
        if (toLock) {
            this.lock();
        } else {
            this.unlock();
        }
    }

    public void lock() {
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
        VSAttachmentConstraint fixed = new VSAttachmentConstraint(selfId, compId, 1.0E-20, (Vector3dc)this.context.self().getPos().fma(this.getSlideDistance(), (Vector3dc)sliDir, new Vector3d()), this.context.comp().getPos(), 1.0E20, 0.0);
        this.overrideConstraint("fix", (VSConstraint)fixed);
        this.isLocked = true;
        this.m_6596_();
    }

    public void unlock() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.removeConstraint("fix");
        this.isLocked = false;
        this.m_6596_();
    }

    public void lockCheck() {
        if (this.lockMode != LockMode.ON) {
            return;
        }
        if (this.targetMode == TargetMode.POSITION) {
            if (Math.abs(this.getSlideDistance() - this.getTarget()) < 0.001) {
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

    public void tryLock() {
        if (this.isLocked) {
            return;
        }
        this.lock();
    }

    public void tryUnlock() {
        if (!this.isLocked) {
            return;
        }
        this.unlock();
    }

    public double getOutputForce() {
        return this.controlForce.read();
    }

    public void setOutputForce(double force) {
        this.controlForce.write(force);
    }

    public DynamicSliderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.plant = new SliderPlant(this);
        this.buildRegistry(SharedKeys.CHEAT_MODE).withBasic(SerializePort.of(this::getCheatMode, this::setCheatMode, SerializeUtils.ofEnum(CheatMode.class))).withClient(ClientBuffer.ofEnum(CheatMode.class)).register();
        this.buildRegistry(SharedKeys.TARGET_MODE).withBasic(SerializePort.of(this::getTargetMode, this::setTargetMode, SerializeUtils.ofEnum(TargetMode.class))).withClient(ClientBuffer.ofEnum(TargetMode.class)).register();
        this.buildRegistry(SharedKeys.LOCK_MODE).withBasic(SerializePort.of(this::getLockMode, this::setLockMode, SerializeUtils.ofEnum(LockMode.class))).withClient(ClientBuffer.ofEnum(LockMode.class)).register();
        this.buildRegistry(SharedKeys.IS_LOCKED).withBasic(SerializePort.of(this::isLocked, bl -> {
            this.isLocked = bl;
        }, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.buildRegistry(SharedKeys.CONTROLLER).withBasic(CompoundTagPort.of(() -> this.getController().serialize(), tag -> this.getController().deserialize((CompoundTag)tag))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).register();
        this.buildRegistry(SharedKeys.TARGET).withBasic(SerializePort.of(() -> this.getController().getTarget(), t -> this.getController().setTarget((double)t), SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).register();
        this.buildRegistry(SharedKeys.VALUE).withBasic(SerializePort.of(() -> this.getController().getValue(), $ -> {}, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).runtimeOnly().register();
        this.panel().registerUnit(SharedKeys.LOCK, this::tryLock);
        this.panel().registerUnit(SharedKeys.UNLOCK, this::tryUnlock);
        this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::destroyConstraints);
        this.registerConstraintKey("fix");
        this.receiver().register(new NumericField(this::getOutputForce, this::setOutputForce, "force"), new DirectReceiver.InitContext(SlotType.FORCE, (Couple<Double>)Couple.create((Object)0.0, (Object)1000.0)), 2).register(new NumericField(this::getTarget, this::setTarget, "target"), new DirectReceiver.InitContext(SlotType.TARGET, (Couple<Double>)Couple.create((Object)0.0, (Object)32.0)), 6).register(new NumericField(() -> this.isLocked() ? 1.0 : 0.0, t -> {
            if (t > 0.001) {
                this.tryLock();
            } else {
                this.tryUnlock();
            }
        }, "locked"), new DirectReceiver.InitContext(SlotType.IS_LOCKED, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), new DirectReceiver.InitContext(SlotType.IS_LOCKED$1, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)));
        this.lazyTickRate = 20;
    }

    @Override
    public void destroyConstraints() {
        super.destroyConstraints();
        this.removeConstraint("fix");
    }

    @Override
    @NotNull
    public Direction getSlideDirection() {
        return this.getDirection();
    }

    public void syncAttachInducer() {
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getCompanionServerShip()).map(DynamicSliderForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalSlider));
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.lockCheck();
        this.syncAttachInducer();
        this.syncForNear(true, FIELD);
        this.lockIfRequested();
        this.kineticPeripheral.tick();
    }

    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return this.receiver().makeToolTip(tooltip, isPlayerSneaking);
    }

    public LogicalSlider getLogicalSlider() {
        if (this.noCompanionShip()) {
            return null;
        }
        return new LogicalSlider(this.getShipOrGroundID(), this.getCompanionShipID(), WorldBlockPos.of(this.f_58857_, this.m_58899_()), this.getSlideDirection(), this.context.self().getPos(), this.context.comp().getPos(), this.targetMode == TargetMode.POSITION, this.cheatMode != CheatMode.NO_REPULSE, !this.isLocked(), this.getOutputForce(), this.getController());
    }

    public boolean isLocked() {
        return this.isLocked;
    }

    protected void displayScreen(ServerPlayer player) {
        double t = this.getController().getTarget();
        double v = this.getSlideDistance();
        boolean m = this.targetMode == TargetMode.POSITION;
        boolean l = this.isLocked();
        boolean c = this.cheatMode == CheatMode.NO_REPULSE;
        PID pidParams = this.getController().PID();
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(t).withDouble(v).withDouble(pidParams.p()).withDouble(pidParams.i()).withDouble(pidParams.d()).withBoolean(m).withBoolean(l).withBoolean(c).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        if (packet.getType() == RegisteredPacketType.TOGGLE_0) {
            this.setCheatMode(this.cheatMode == CheatMode.NONE);
        }
        if (packet.getType() == RegisteredPacketType.TOGGLE_1) {
            this.setLockMode(this.lockMode == LockMode.OFF);
        }
    }

    @Override
    public String receiverName() {
        return "slider";
    }

    @Override
    public IKineticPeripheral peripheral() {
        return this.kineticPeripheral;
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }
}

