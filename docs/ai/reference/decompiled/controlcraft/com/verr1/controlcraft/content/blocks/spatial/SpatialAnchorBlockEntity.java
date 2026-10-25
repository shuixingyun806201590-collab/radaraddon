/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
 *  com.simibubi.create.foundation.utility.Couple
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Vec3i
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 */
package com.verr1.controlcraft.content.blocks.spatial;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.spatial.SpatialAnchorBlock;
import com.verr1.controlcraft.content.cctweaked.peripheral.SpatialAnchorPeripheral;
import com.verr1.controlcraft.content.gui.layouts.api.IScheduleProvider;
import com.verr1.controlcraft.content.gui.layouts.api.ISerializableSchedule;
import com.verr1.controlcraft.content.valkyrienskies.attachments.SpatialForceInducer;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.api.ISpatialTarget;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.control.SpatialSchedule;
import com.verr1.controlcraft.foundation.data.logical.LogicalSpatial;
import com.verr1.controlcraft.foundation.managers.SpatialLinkManager;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSGetterUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class SpatialAnchorBlockEntity
extends OnShipBlockEntity
implements IBruteConnectable,
IReceiver,
IPacketHandler,
IScheduleProvider,
IHaveGoggleInformation {
    private final int MAX_DISTANCE_CAN_LINK = BlockPropertyConfig._MAX_DISTANCE_SPATIAL_CAN_LINK;
    private final int MAX_DISTANCE_SQRT_CAN_LINK = this.MAX_DISTANCE_CAN_LINK * this.MAX_DISTANCE_CAN_LINK;
    public static NetworkKey IS_RUNNING = NetworkKey.create("is_running");
    public static NetworkKey IS_STATIC = NetworkKey.create("is_static");
    public static NetworkKey OFFSET = NetworkKey.create("portPos");
    public static NetworkKey PROTOCOL = NetworkKey.create("protocol");
    private boolean isRunning = false;
    private ISpatialTarget tracking = null;
    private boolean isStatic = false;
    private final DirectReceiver receiver = new DirectReceiver();
    private double anchorOffset = 2.0;
    private long protocol = 0L;
    private SpatialSchedule schedule = new SpatialSchedule().withPPID(18.0, 3.0, 12.0, 10.0);
    private SpatialAnchorPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @Override
    public SpatialSchedule getSchedule() {
        return this.schedule;
    }

    public boolean isRunning() {
        return this.isRunning;
    }

    public ISpatialTarget getTracking() {
        return this.tracking;
    }

    public LogicalSpatial getLogicalSpatial() {
        return new LogicalSpatial(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this.getAlign(), this.getForward(), this.getShipOrGroundID(), this.getDimensionID(), this.shouldDrive(), this.isStatic, this.protocol, this.getSchedule());
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new SpatialAnchorPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public void setProtocol(long protocol) {
        this.protocol = protocol;
    }

    public long getProtocol() {
        return this.protocol;
    }

    public boolean shouldDrive() {
        return this.isRunning && !this.isStatic && this.tracking != null;
    }

    public void setAnchorOffset(double anchorOffset) {
        this.anchorOffset = anchorOffset;
    }

    public double getAnchorOffset() {
        return this.anchorOffset;
    }

    public void setStatic(Boolean aStatic) {
        this.isStatic = aStatic;
    }

    public boolean isStatic() {
        return this.isStatic;
    }

    public void setRunning(boolean running) {
        this.isRunning = running;
    }

    public Direction getVertical() {
        boolean isFlipped = (Boolean)this.m_58900_().m_61143_((Property)SpatialAnchorBlock.FLIPPED);
        return isFlipped ? this.getVerticalUnflipped().m_122424_() : this.getVerticalUnflipped();
    }

    public Direction getVerticalUnflipped() {
        Direction facing = (Direction)this.m_58900_().m_61143_((Property)DirectionalKineticBlock.FACING);
        Boolean align = (Boolean)this.m_58900_().m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        if (facing.m_122434_() != Direction.Axis.X) {
            if (align.booleanValue()) {
                return Direction.EAST;
            }
            return facing.m_122434_() == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
        }
        if (align.booleanValue()) {
            return Direction.UP;
        }
        return Direction.SOUTH;
    }

    public void activateWhenRunning() {
        if (!this.isRunning()) {
            return;
        }
        if (this.f_58857_.f_46443_) {
            return;
        }
        SpatialLinkManager.activate(this.getLogicalSpatial());
    }

    public void trackNearestWhenRunning() {
        if (!this.isRunning()) {
            return;
        }
        ISpatialTarget nearest = SpatialLinkManager.link(this.getLogicalSpatial());
        this.setTracking(nearest);
    }

    public void setTracking(ISpatialTarget tracking) {
        if (!this.filter(tracking)) {
            this.tracking = null;
            return;
        }
        this.tracking = tracking;
    }

    public void updateSchedule() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        if (!this.isOnShip()) {
            return;
        }
        if (this.getTracking() == null || this.getTracking().pos() == this.m_58899_() || this.isStatic) {
            return;
        }
        this.updateSchedule(this.tracking);
    }

    public boolean filter(ISpatialTarget tracking) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return false;
        }
        if (tracking == null) {
            return false;
        }
        if (tracking.pos() == this.m_58899_()) {
            return false;
        }
        if (!this.getDimensionID().equals(tracking.dimensionID())) {
            return false;
        }
        if (tracking.shipID() == this.getShipOrGroundID()) {
            return false;
        }
        Vector3d vector3d = new Vector3d();
        return !(tracking.vPos().sub((Vector3dc)VSGetterUtils.getAbsolutePosition(WorldBlockPos.of(this.f_58857_, this.m_58899_())), vector3d).lengthSquared() > (double)this.MAX_DISTANCE_SQRT_CAN_LINK);
    }

    private void updateSchedule(ISpatialTarget spatial) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        LoadedServerShip ship = this.getLoadedServerShip();
        if (ship == null) {
            return;
        }
        BlockPos c_pos = this.m_58899_();
        Direction c_align = this.getDirection();
        Direction c_forward = this.getVertical();
        Quaterniondc q_base = spatial.qBase();
        Quaterniond q_extra = VSMathUtils.rotationToAlign(spatial.align(), spatial.forward(), c_align, c_forward);
        Quaterniond q_target = q_base.mul((Quaterniondc)q_extra, new Quaterniond());
        Vector3d dir = ValkyrienSkies.set(new Vector3d(), c_align.m_122436_()).mul(this.anchorOffset);
        Vector3d cFace_sc = ValkyrienSkies.set(new Vector3d(), (Vec3i)c_pos).add((Vector3dc)dir);
        Vector3dc cCenter_sc = ship.getInertiaData().getCenterOfMassInShip();
        Vector3d relative_r_sc = new Vector3d((Vector3dc)cFace_sc).sub(cCenter_sc, new Vector3d());
        Vector3d relative_r_wc = q_target.transform((Vector3dc)relative_r_sc, new Vector3d());
        Vector3dc tFace_wc = spatial.vPos();
        Vector3d p_target = new Vector3d(tFace_wc).sub((Vector3dc)relative_r_wc, new Vector3d());
        this.schedule.overrideTarget((Quaterniondc)q_target, (Vector3dc)p_target);
    }

    public void syncAttachedInducer() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getLoadedServerShip()).map(SpatialForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalSpatial));
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.activateWhenRunning();
        this.trackNearestWhenRunning();
        this.syncAttachedInducer();
        this.updateSchedule();
        this.syncForNear(true, IS_STATIC, IS_RUNNING, FIELD);
    }

    @Override
    public void bruteDirectionalConnectWith(BlockPos pos, Direction align, Direction forward) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.tracking = new LogicalSpatial(WorldBlockPos.of(this.f_58857_, this.m_58899_()), align, forward, VSGetterUtils.getLoadedServerShip((ServerLevel)this.f_58857_, pos).map(Ship::getId).orElse(-1L), this.getDimensionID(), true, true, this.protocol, new SpatialSchedule());
    }

    @Override
    public Direction getAlign() {
        return this.getDirection();
    }

    @Override
    public Direction getForward() {
        return this.getVertical();
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.syncForNear(true, FIELD);
    }

    @Override
    public String receiverName() {
        return "spatial anchor";
    }

    public void flip() {
        this.setFlipped(!this.isFlipped());
    }

    public boolean isFlipped() {
        return (Boolean)this.m_58900_().m_61143_((Property)SpatialAnchorBlock.FLIPPED);
    }

    public void setFlipped(boolean flipped) {
        MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_((Property)SpatialAnchorBlock.FLIPPED, (Comparable)Boolean.valueOf(flipped)));
    }

    public SpatialAnchorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.buildRegistry(ISerializableSchedule.SCHEDULE).withBasic(CompoundTagPort.of(() -> this.schedule.serialize(), tag -> this.schedule.deserialize((CompoundTag)tag))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.buildRegistry(IS_RUNNING).withBasic(SerializePort.of(this::isRunning, this::setRunning, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).dispatchToSync().register();
        this.buildRegistry(IS_STATIC).withBasic(SerializePort.of(this::isStatic, this::setStatic, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).dispatchToSync().register();
        this.buildRegistry(OFFSET).withBasic(SerializePort.of(this::getAnchorOffset, this::setAnchorOffset, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(PROTOCOL).withBasic(SerializePort.of(this::getProtocol, this::setProtocol, SerializeUtils.LONG)).withClient(ClientBuffer.LONG.get()).register();
        this.receiver().register(new NumericField(this::getAnchorOffset, this::setAnchorOffset, "portPos"), new DirectReceiver.InitContext(SlotType.OFFSET, (Couple<Double>)Couple.create((Object)0.0, (Object)10.0)), new DirectReceiver.InitContext(SlotType.OFFSET, (Couple<Double>)Couple.create((Object)0.0, (Object)10.0))).register(new NumericField(() -> this.isRunning() ? 1.0 : 0.0, t -> this.setRunning(t > 0.01), "isRunning"), new DirectReceiver.InitContext(SlotType.IS_RUNNING, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0))).register(new NumericField(() -> this.isStatic() ? 1.0 : 0.0, t -> this.setStatic(t > 0.01), "isStatic"), new DirectReceiver.InitContext(SlotType.IS_STATIC, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)));
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return this.receiver().makeToolTip(tooltip, isPlayerSneaking);
    }
}

