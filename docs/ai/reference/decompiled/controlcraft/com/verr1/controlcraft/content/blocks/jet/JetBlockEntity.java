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
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.blocks.jet;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.JetPeripheral;
import com.verr1.controlcraft.content.valkyrienskies.attachments.JetForceInducer;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.JetPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.logical.LogicalJet;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class JetBlockEntity
extends OnShipBlockEntity
implements IReceiver,
IPacketHandler,
IHaveGoggleInformation,
IPlant {
    public SynchronizedField<Double> horizontalAngle = new SynchronizedField<Double>(0.0);
    public SynchronizedField<Double> verticalAngle = new SynchronizedField<Double>(0.0);
    public SynchronizedField<Double> thrust = new SynchronizedField<Double>(0.0);
    public static NetworkKey THRUST = NetworkKey.create("thrust");
    public static NetworkKey HORIZONTAL_ANGLE = NetworkKey.create("horizontal_angle");
    public static NetworkKey VERTICAL_ANGLE = NetworkKey.create("vertical_angle");
    public boolean canVectorize = false;
    private JetPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private final JetPlant plant;
    private final DirectReceiver receiver = new DirectReceiver();
    private static final double SQRT_2 = Math.sqrt(2.0);

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    public void setOutputThrust(Vector3d hvt) {
        Vector3d hvt_norm = MathUtils.safeNormalize((Vector3dc)hvt);
        double scale = hvt.length();
        double h = Math.asin(hvt_norm.x);
        double cosh = Math.cos(h);
        cosh = Math.signum(cosh) * 1.0E-10 + cosh;
        double v = Math.asin(MathUtils.clamp(hvt_norm.y / cosh, 0.9999999999));
        this.horizontalAngle.write(h);
        this.verticalAngle.write(v);
        this.thrust.write(scale);
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new JetPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public Direction getVertical() {
        Direction currentDir = this.getDirection();
        if (currentDir.m_122434_() != Direction.Axis.Y) {
            return Direction.UP;
        }
        if (currentDir == Direction.UP) {
            return Direction.NORTH;
        }
        return Direction.SOUTH;
    }

    public Direction getHorizontal() {
        return this.getVertical().m_175364_(this.getDirection().m_122434_());
    }

    public Vector3d getVerticalJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getVertical().m_122436_());
    }

    public Vector3d getHorizontalJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getHorizontal().m_122436_());
    }

    public static Vector3d getThrustDir(double h, double v, Vector3dc basis_h, Vector3dc basis_v, Vector3dc basis_t) {
        double sh = Math.sin(h);
        double sv = Math.sin(v) * Math.cos(h);
        double st = Math.cos(v) * Math.cos(h);
        Vector3d dir = new Vector3d().fma(sh, basis_h).fma(sv, basis_v).fma(st, basis_t).normalize();
        return dir;
    }

    @Nullable
    public LogicalJet getLogicalJet() {
        Vector3d basis_h = this.getHorizontalJOML();
        Vector3d basis_v = this.getVerticalJOML();
        Vector3d basis_t = this.frontLocal();
        double h = this.canVectorize ? this.horizontalAngle.read() : 0.0;
        double v = this.canVectorize ? this.verticalAngle.read() : 0.0;
        Vector3d dir = JetBlockEntity.getThrustDir(h, v, (Vector3dc)basis_h, (Vector3dc)basis_v, (Vector3dc)basis_t);
        double t = this.thrust.read();
        return new LogicalJet(dir, t, WorldBlockPos.of(this.f_58857_, this.m_58899_()));
    }

    public void syncAttachedJet() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        BlockPos jetPos = this.m_58899_().m_121945_(this.getDirection().m_122424_());
        BlockEntity blockEntity = this.f_58857_.getExistingBlockEntity(jetPos);
        if (!(blockEntity instanceof JetRudderBlockEntity)) {
            this.canVectorize = false;
            return;
        }
        JetRudderBlockEntity jet = (JetRudderBlockEntity)blockEntity;
        this.canVectorize = true;
        jet.setAnimatedAngles(this.horizontalAngle.read(), this.verticalAngle.read(), this.thrust.read());
    }

    public void syncAttachedInducer() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getLoadedServerShip()).map(JetForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalJet));
    }

    @Override
    public void tickServer() {
        this.syncAttachedJet();
        this.syncAttachedInducer();
    }

    @Override
    public String receiverName() {
        return "Jet";
    }

    public JetBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.plant = new JetPlant(this);
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> {
            this.receiver().deserialize((CompoundTag)t);
            this.queueUpdate(FIELD);
        })).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.buildRegistry(THRUST).withBasic(SerializePort.of(this.thrust::read, this.thrust::write, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).dispatchToSync().register();
        this.buildRegistry(HORIZONTAL_ANGLE).withBasic(SerializePort.of(this.horizontalAngle::read, this.horizontalAngle::write, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).dispatchToSync().register();
        this.buildRegistry(VERTICAL_ANGLE).withBasic(SerializePort.of(this.verticalAngle::read, this.verticalAngle::write, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).dispatchToSync().register();
        this.receiver().register(new NumericField(this.horizontalAngle::read, this.horizontalAngle::write, "horizontal"), new DirectReceiver.InitContext(SlotType.HORIZONTAL_TILT, (Couple<Double>)Couple.create((Object)0.0, (Object)10000.0)), 6).register(new NumericField(this.verticalAngle::read, this.verticalAngle::write, "vertical"), new DirectReceiver.InitContext(SlotType.VERTICAL_TILT, (Couple<Double>)Couple.create((Object)0.0, (Object)10000.0)), 6).register(new NumericField(this.thrust::read, this.thrust::write, "horizontal"), new DirectReceiver.InitContext(SlotType.THRUST, (Couple<Double>)Couple.create((Object)0.0, (Object)10000.0)), 4);
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return this.receiver().makeToolTip(tooltip, isPlayerSneaking);
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }
}
