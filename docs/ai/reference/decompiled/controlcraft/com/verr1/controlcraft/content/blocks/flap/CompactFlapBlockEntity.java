/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllSoundEvents
 *  com.simibubi.create.content.contraptions.AbstractContraptionEntity
 *  com.simibubi.create.content.contraptions.AssemblyException
 *  com.simibubi.create.content.contraptions.Contraption
 *  com.simibubi.create.content.contraptions.bearing.BearingBlock
 *  com.simibubi.create.content.contraptions.bearing.BearingContraption
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.foundation.utility.Color
 *  com.simibubi.create.foundation.utility.Couple
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat$Chaser
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.HolderGetter
 *  net.minecraft.core.Vec3i
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.NbtUtils
 *  net.minecraft.nbt.Tag
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.block.Blocks
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.phys.Vec3
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.blocks.flap;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.utility.Color;
import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftClient;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlock;
import com.verr1.controlcraft.content.blocks.flap.FlapContraptionEntity;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlock;
import com.verr1.controlcraft.content.cctweaked.peripheral.CompactFlapPeripheral;
import com.verr1.controlcraft.content.valkyrienskies.attachments.FlapForceInducer;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.FlapPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.WingContraption;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.logical.LogicalFlap;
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
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CompactFlapBlockEntity
extends OnShipBlockEntity
implements IReceiver,
IPlant {
    private double lastSyncedAngle = Double.NaN;
    private double lastSyncedTilt = Double.NaN;
    private double lastSyncedOffset = Double.NaN;
    private double lastSyncedLift = Double.NaN;
    private double lastSyncedDrag = Double.NaN;
    private double lastSyncedBias = Double.NaN;
    private boolean lastSyncedLegacy = false;
    private int lastSyncedContraptionId = -1;
    private static final double EPS = 1.0E-6;
    public SynchronizedField<Double> angle = new SynchronizedField<Double>(0.0);
    public SynchronizedField<Double> tilt = new SynchronizedField<Double>(0.0);
    public static final NetworkKey ANGLE = NetworkKey.create("attack_angle");
    public static final NetworkKey TILT = NetworkKey.create("attack_tilt");
    public static final NetworkKey OFFSET = NetworkKey.create("angle_offset");
    public static final NetworkKey LIFT = NetworkKey.create("lift");
    public static final NetworkKey DRAG = NetworkKey.create("drag");
    public static final NetworkKey BIAS = NetworkKey.create("bias");
    public static final NetworkKey LEGACY = NetworkKey.create("legacy");
    public static final NetworkKey ASM = NetworkKey.create("c_asm");
    public static final NetworkKey C_WIDTH = NetworkKey.create("c_width");
    public static final NetworkKey DUMP_MATERIAL = NetworkKey.create("dump_material");
    private final DirectReceiver receiver = new DirectReceiver();
    private final FlapPlant plant;
    private double offset = 0.0;
    private boolean legacyAeroDynamic = true;
    private double bias = 0.0;
    private double resistRatio = 30.0;
    private double liftRatio = 150.0;
    protected LerpedFloat clientAnimatedAngle = LerpedFloat.angular();
    protected LerpedFloat clientAnimatedTilt = LerpedFloat.angular();
    private CompactFlapPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private int assembleNextTickSign = 0;
    private double clientRenderOffset = 0.0;
    private Direction clientRenderVertical = Direction.UP;
    private double clientFlapWidth = 1.0;
    private BlockState renderMaterial = Blocks.f_50016_.m_49966_();
    private int clientContraptionId = 0;
    private double lastAngle = Double.NaN;
    private double lastTilt = Double.NaN;
    private double lastOffset = Double.NaN;
    private double lastLift = Double.NaN;
    private double lastDrag = Double.NaN;
    private double lastBias = Double.NaN;
    private boolean lastLegacy = false;
    protected FlapContraptionEntity physicalWing;
    protected double visualAngle;
    protected boolean running;

    private boolean isAngleChanged() {
        return Math.abs(this.angle.read() - this.lastSyncedAngle) > 1.0E-6 || Math.abs(this.tilt.read() - this.lastSyncedTilt) > 1.0E-6 || Math.abs(this.offset - this.lastSyncedOffset) > 1.0E-6 || Math.abs(this.liftRatio - this.lastSyncedLift) > 1.0E-6 || Math.abs(this.resistRatio - this.lastSyncedDrag) > 1.0E-6 || Math.abs(this.bias - this.lastSyncedBias) > 1.0E-6 || this.legacyAeroDynamic != this.lastSyncedLegacy;
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new CompactFlapPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public CompactFlapBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.plant = new FlapPlant(this);
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.buildRegistry(ANGLE).withBasic(SerializePort.of(this::angle, this::setAngle, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(TILT).withBasic(SerializePort.of(this::tilt, this::setTilt, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(LEGACY).withBasic(SerializePort.of(this::legacyAeroDynamic, this::setLegacyAeroDynamic, SerializeUtils.BOOLEAN)).withClient(ClientBuffer.BOOLEAN.get()).register();
        this.buildRegistry(OFFSET).withBasic(SerializePort.of(this::getOffset, this::setOffset, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(LIFT).withBasic(SerializePort.of(this::getLiftRatio, this::setLiftRatio, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(C_WIDTH).withBasic(SerializePort.of(this::clientFlapWidth, this::setClientFlapWidth, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(DRAG).withBasic(SerializePort.of(this::getResistRatio, this::setResistRatio, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(BIAS).withBasic(SerializePort.of(this::getBias, this::setBias, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.buildRegistry(ASM).withBasic(SerializePort.of(this::clientContraptionId, this::setClientContraptionId, SerializeUtils.INT)).dispatchToSync().runtimeOnly().register();
        this.panel().registerUnit(SharedKeys.ASSEMBLE, this::assemble);
        this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::disassemble);
        this.panel().registerUnit(DUMP_MATERIAL, this::dumpMaterial);
        this.receiver().register(new NumericField(() -> this.angle.read(), a -> {
            this.angle.write((Double)a);
            this.queueUpdate(ANGLE);
        }, "angle"), new DirectReceiver.InitContext(SlotType.DEGREE, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), 8).register(new NumericField(() -> this.tilt.read(), a -> {
            this.tilt.write((Double)a);
            this.queueUpdate(TILT);
        }, "tilt"), new DirectReceiver.InitContext(SlotType.TILT, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), 8);
    }

    public int clientContraptionId() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return this.clientContraptionId;
        }
        return this.physicalWing == null ? -1 : this.physicalWing.m_19879_();
    }

    public void setClientContraptionId(int clientContraptionId) {
        Entity e;
        if (clientContraptionId == this.clientContraptionId) {
            return;
        }
        this.clientContraptionId = clientContraptionId;
        if (this.f_58857_ != null && this.f_58857_.f_46443_ && (e = this.f_58857_.m_6815_(clientContraptionId)) instanceof FlapContraptionEntity) {
            FlapContraptionEntity flap;
            this.physicalWing = flap = (FlapContraptionEntity)e;
        }
    }

    public double clientFlapWidth() {
        return this.clientFlapWidth;
    }

    public void setClientFlapWidth(double clientFlapWidth) {
        double clamped = MathUtils.clamp(clientFlapWidth, 0.25, 1.0);
        if (Double.compare(this.clientFlapWidth, clamped) == 0) {
            return;
        }
        this.clientFlapWidth = clamped;
        this.queueUpdate(C_WIDTH);
    }

    public BlockState renderMaterial() {
        return this.renderMaterial;
    }

    public boolean hasRenderMaterial() {
        return this.renderMaterial != null && !this.renderMaterial.m_60795_();
    }

    public void setRenderMaterial(BlockState renderMaterial) {
        BlockState sanitized;
        BlockState blockState = sanitized = renderMaterial == null ? Blocks.f_50016_.m_49966_() : renderMaterial;
        if (this.renderMaterial == sanitized || this.renderMaterial.equals(sanitized)) {
            return;
        }
        this.renderMaterial = sanitized;
        this.m_6596_();
        if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.sendData();
        }
    }

    public void dumpMaterial() {
        this.setRenderMaterial(Blocks.f_50016_.m_49966_());
    }

    public boolean legacyAeroDynamic() {
        return this.legacyAeroDynamic;
    }

    public void setLegacyAeroDynamic(boolean legacyAeroDynamic) {
        this.legacyAeroDynamic = legacyAeroDynamic;
    }

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    private Vector3d getBaseNormal() {
        Direction dir = this.getDirection();
        if (dir == Direction.UP) {
            return new Vector3d(0.0, 0.0, 1.0);
        }
        if (dir == Direction.DOWN) {
            return new Vector3d(0.0, 0.0, -1.0);
        }
        return new Vector3d(0.0, 1.0, 0.0);
    }

    private Vector3d getRotateAxis() {
        return this.frontLocal();
    }

    private Vector3d getTiltAxis() {
        Direction tiltAxis = this.leftDirection();
        return ValkyrienSkies.set(new Vector3d(), tiltAxis.m_122436_());
    }

    @Override
    public Direction leftDirection() {
        BlockState state = this.m_58900_();
        if (state.m_61138_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE)) {
            Direction direction = this.getDirection();
            boolean alignFirst = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
            boolean flipped = false;
            if (state.m_61138_((Property)AbstractJointBlock.FLIPPED)) {
                flipped = (Boolean)state.m_61143_((Property)AbstractJointBlock.FLIPPED);
            }
            Direction d0 = switch (direction) {
                default -> throw new IncompatibleClassChangeError();
                case Direction.SOUTH, Direction.NORTH -> {
                    if (alignFirst) {
                        yield Direction.WEST;
                    }
                    yield Direction.UP;
                }
                case Direction.EAST -> {
                    if (alignFirst) {
                        yield Direction.UP;
                    }
                    yield Direction.SOUTH;
                }
                case Direction.WEST -> {
                    if (alignFirst) {
                        yield Direction.UP;
                    }
                    yield Direction.NORTH;
                }
                case Direction.UP, Direction.DOWN -> alignFirst ? Direction.WEST : Direction.NORTH;
            };
            return flipped ? d0.m_122424_() : d0;
        }
        return CompactFlapBlockEntity.left(this.getDirection());
    }

    public static Direction left(Direction direction) {
        if (direction.m_122434_().m_122479_()) {
            return direction.m_175364_(Direction.Axis.Y);
        }
        return direction.m_175364_(Direction.Axis.Z);
    }

    private Vector3d getNormal() {
        Vector3d baseNormal = this.getBaseNormal();
        Vector3d rotateAxis = this.getRotateAxis();
        Vector3d tiltAxis = this.getTiltAxis();
        double radians0 = Math.toRadians(MathUtils.angleReset(this.angle.read() + this.offset));
        double radians1 = Math.toRadians(MathUtils.angleReset(this.tilt.read()));
        return baseNormal.rotateAxis(radians0, rotateAxis.x(), rotateAxis.y(), rotateAxis.z()).rotateAxis(radians1, tiltAxis.x(), tiltAxis.y(), tiltAxis.z());
    }

    public LogicalFlap getLogicalFlap() {
        return new LogicalFlap(this.m_58899_(), this.getNormal(), this.liftRatio, this.resistRatio, this.legacyAeroDynamic);
    }

    public void checkAssembleRequest() {
        if (this.assembleNextTickSign == 1) {
            this.assemble();
        }
        if (this.assembleNextTickSign == -1) {
            this.disassemble();
        }
        this.assembleNextTickSign = 0;
    }

    public void requestAssemble(boolean toAssemble) {
        this.assembleNextTickSign = toAssemble ? 1 : -1;
    }

    private void db_renderNormal() {
        Vector3d n = this.getNormal();
        Vector3d start = ValkyrienSkies.toJOML(this.m_58899_().m_252807_());
        Vector3d end = start.fma(2.0, (Vector3dc)n, new Vector3d());
        ControlCraftClient.CLIENT_LERPED_OUTLINER.showLine("debug_flap_normal" + this.m_58899_().m_121878_(), ValkyrienSkies.toMinecraft((Vector3dc)start), ValkyrienSkies.toMinecraft((Vector3dc)end)).colored(Color.RED.setAlpha(0.6f)).lineWidth(0.3f);
    }

    public double getOffset() {
        return this.offset;
    }

    public void setOffset(double offset) {
        if (Double.compare(this.offset, offset) == 0) {
            return;
        }
        this.offset = offset;
        this.queueUpdate(OFFSET);
    }

    public double getResistRatio() {
        return this.resistRatio;
    }

    public void setResistRatio(double resistRatio) {
        double val = Math.abs(resistRatio);
        if (Double.compare(this.resistRatio, val) == 0) {
            return;
        }
        this.resistRatio = val;
        this.queueUpdate(DRAG);
    }

    public double getLiftRatio() {
        return this.liftRatio;
    }

    public void setLiftRatio(double liftRatio) {
        double val = Math.abs(liftRatio);
        if (Double.compare(this.liftRatio, val) == 0) {
            return;
        }
        this.liftRatio = val;
        this.queueUpdate(LIFT);
    }

    public double getBias() {
        return this.bias;
    }

    public void setBias(double bias) {
        if (Double.compare(this.bias, bias) == 0) {
            return;
        }
        this.bias = bias;
        this.queueUpdate(BIAS);
    }

    private void syncAttachInducerIfNeeded() {
        boolean changed;
        double currentAngle = this.angle.read();
        double currentTilt = this.tilt.read();
        double currentOffset = this.offset;
        double currentLift = this.liftRatio;
        double currentDrag = this.resistRatio;
        double currentBias = this.bias;
        boolean currentLegacy = this.legacyAeroDynamic;
        boolean bl = changed = Double.compare(currentAngle, this.lastSyncedAngle) != 0 || Double.compare(currentTilt, this.lastSyncedTilt) != 0 || Double.compare(currentOffset, this.lastSyncedOffset) != 0 || Double.compare(currentLift, this.lastSyncedLift) != 0 || Double.compare(currentDrag, this.lastSyncedDrag) != 0 || Double.compare(currentBias, this.lastSyncedBias) != 0 || currentLegacy != this.lastSyncedLegacy;
        if (!changed) {
            return;
        }
        this.lastSyncedAngle = currentAngle;
        this.lastSyncedTilt = currentTilt;
        this.lastSyncedOffset = currentOffset;
        this.lastSyncedLift = currentLift;
        this.lastSyncedDrag = currentDrag;
        this.lastSyncedBias = currentBias;
        this.lastSyncedLegacy = currentLegacy;
        Optional.ofNullable(this.getLoadedServerShip()).map(FlapForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalFlap));
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.syncAttachInducer();
        this.checkAssembleRequest();
    }

    @Override
    public void tickCommon() {
        super.tickCommon();
        if (this.physicalWing != null) {
            this.applyRotation();
        }
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        int currentId = this.clientContraptionId();
        if (currentId != this.lastSyncedContraptionId) {
            this.lastSyncedContraptionId = currentId;
            this.queueUpdate(ASM);
        }
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.tickAnimationData();
        this.refreshClientRenderOffset();
    }

    private void syncAttachInducer() {
        Optional.ofNullable(this.getLoadedServerShip()).map(FlapForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalFlap));
    }

    public double angle() {
        return this.angle.read();
    }

    public void setAngle(double angle) {
        double clamped = MathUtils.angleReset(angle);
        if (Double.compare(this.angle.read(), clamped) == 0) {
            return;
        }
        this.angle.write(clamped);
        this.queueUpdate(ANGLE);
    }

    public double tilt() {
        return this.tilt.read();
    }

    public void setTilt(double tilt) {
        double clamped = MathUtils.angleReset(tilt);
        if (Double.compare(this.tilt.read(), clamped) == 0) {
            return;
        }
        this.tilt.write(clamped);
        this.queueUpdate(TILT);
    }

    @Override
    public String receiverName() {
        return "compact_flap";
    }

    public void destroy() {
        if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.disassemble();
        }
        super.destroy();
    }

    @Override
    public void remove() {
        if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.disassemble();
        }
        super.remove();
    }

    public LerpedFloat getClientAnimatedAngle() {
        return this.clientAnimatedAngle;
    }

    public LerpedFloat getClientAnimatedTilt() {
        return this.clientAnimatedTilt;
    }

    private void tickAnimationData() {
        this.clientAnimatedAngle.chase(this.angle.read() + this.offset, 0.1, LerpedFloat.Chaser.EXP);
        this.clientAnimatedAngle.tickChaser();
        this.clientAnimatedTilt.chase(this.tilt.read().doubleValue(), 0.1, LerpedFloat.Chaser.EXP);
        this.clientAnimatedTilt.tickChaser();
    }

    private static double angleFix(Direction direction, double realAngle) {
        return realAngle;
    }

    public boolean isAssembled() {
        return this.physicalWing != null;
    }

    public void assemble() {
        if (this.isAssembled()) {
            return;
        }
        if (this.f_58857_ == null || !(this.f_58857_.m_8055_(this.f_58858_).m_60734_() instanceof BearingBlock)) {
            return;
        }
        Direction direction = this.getDirection();
        Direction left = this.leftDirection();
        WingContraption wingContraption = new WingContraption(direction);
        try {
            if (!wingContraption.assemble(this.f_58857_, this.f_58858_)) {
                return;
            }
            Object lastException = null;
        }
        catch (AssemblyException e) {
            AssemblyException lastException = e;
            ControlCraft.LOGGER.info(e.toString());
            this.sendData();
            return;
        }
        this.running = true;
        wingContraption.removeBlocksFromWorld(this.f_58857_, BlockPos.f_121853_);
        this.physicalWing = FlapContraptionEntity.create(this.f_58857_, this, (Contraption)wingContraption);
        this.setContraptionAnchor(this.physicalWing);
        this.physicalWing.setAngleDirection(direction);
        this.physicalWing.setTiltDirection(left);
        this.f_58857_.m_7967_((Entity)this.physicalWing);
        AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(this.f_58857_, (Vec3i)this.f_58858_);
        this.visualAngle = 0.0;
        this.queueUpdate(ASM);
        this.sendData();
    }

    public void disassemble() {
        if (!this.isAssembled()) {
            return;
        }
        this.visualAngle = 0.0;
        this.running = false;
        this.physicalWing.disassemble();
        AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(this.f_58857_, (Vec3i)this.f_58858_);
        this.physicalWing = null;
        this.queueUpdate(ASM);
        this.sendData();
    }

    protected void applyRotation() {
        if (this.f_58857_ == null) {
            return;
        }
        if (this.physicalWing == null) {
            return;
        }
        this.setContraptionAnchor(this.physicalWing);
        float wingAngle = this.f_58857_.f_46443_ ? this.clientAnimatedAngle.getValue() : (float)((double)this.angle.read().floatValue() + this.offset);
        float wingTilt = this.f_58857_.f_46443_ ? this.clientAnimatedTilt.getValue() : this.tilt.read().floatValue();
        this.physicalWing.setAngle((float)CompactFlapBlockEntity.angleFix(this.getDirection(), wingAngle));
        this.physicalWing.setTilt((float)CompactFlapBlockEntity.angleFix(this.getDirection(), wingTilt));
        this.physicalWing.setAngleDirection(this.getDirection());
        this.physicalWing.setTiltDirection(this.leftDirection());
    }

    public boolean isAttachedTo(AbstractContraptionEntity contraption) {
        return contraption == this.physicalWing;
    }

    @Override
    public void initializeClient() {
        super.initializeClient();
        this.handler().request(true, ANGLE, TILT, C_WIDTH);
    }

    public void attach(FlapContraptionEntity contraption) {
        BlockState blockState = this.m_58900_();
        if (!(contraption.getContraption() instanceof BearingContraption)) {
            return;
        }
        if (!blockState.m_61138_((Property)BearingBlock.FACING)) {
            return;
        }
        this.physicalWing = contraption;
        this.m_6596_();
        this.setContraptionAnchor(this.physicalWing);
        if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
            this.sendData();
        }
    }

    private Vec3 getContraptionAnchor() {
        BlockPos anchor = this.f_58858_.m_121945_(this.getDirection());
        return Vec3.m_82528_((Vec3i)anchor);
    }

    private void setContraptionAnchor(FlapContraptionEntity contraption) {
        Vec3 anchor = this.getContraptionAnchor();
        if (Math.abs(contraption.m_20185_() - anchor.f_82479_) < 1.0E-6 && Math.abs(contraption.m_20186_() - anchor.f_82480_) < 1.0E-6 && Math.abs(contraption.m_20189_() - anchor.f_82481_) < 1.0E-6) {
            return;
        }
        contraption.m_6034_(anchor.f_82479_, anchor.f_82480_, anchor.f_82481_);
    }

    public void setAngle(float v) {
        this.setVisualAngle(v);
    }

    public void setVisualAngle(double forcedAngle) {
        this.visualAngle = MathUtils.angleReset((float)forcedAngle);
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }

    public double clientRenderOffset() {
        return this.clientRenderOffset;
    }

    public Direction clientRenderVertical() {
        return this.clientRenderVertical;
    }

    public void refreshClientRenderOffset() {
        this.clientRenderOffset = CompactFlapBlock.getVerticalOffset(this.m_58900_());
        this.clientRenderVertical = CompactFlapBlock.getVerticalAxis(this.m_58900_());
    }

    @Override
    protected void writeExtra(CompoundTag compound) {
        super.writeExtra(compound);
        if (this.renderMaterial != null && !this.renderMaterial.m_60795_()) {
            compound.m_128365_("RenderMaterial", (Tag)NbtUtils.m_129202_((BlockState)this.renderMaterial));
        }
    }

    @Override
    protected void readExtra(CompoundTag compound) {
        super.readExtra(compound);
        this.renderMaterial = compound.m_128441_("RenderMaterial") ? NbtUtils.m_247651_((HolderGetter)this.blockHolderGetter(), (CompoundTag)compound.m_128469_("RenderMaterial")) : Blocks.f_50016_.m_49966_();
    }
}

