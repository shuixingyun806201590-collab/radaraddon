/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllSoundEvents
 *  com.simibubi.create.content.contraptions.AbstractContraptionEntity
 *  com.simibubi.create.content.contraptions.AssemblyException
 *  com.simibubi.create.content.contraptions.Contraption
 *  com.simibubi.create.content.contraptions.ControlledContraptionEntity
 *  com.simibubi.create.content.contraptions.IControlContraption
 *  com.simibubi.create.content.contraptions.bearing.BearingBlock
 *  com.simibubi.create.content.contraptions.bearing.BearingContraption
 *  com.simibubi.create.content.contraptions.bearing.IBearingBlockEntity
 *  com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation
 *  com.simibubi.create.foundation.utility.Couple
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat$Chaser
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Vec3i
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.util.Mth
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  net.minecraftforge.network.NetworkEvent$Context
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.flap;

import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.content.contraptions.bearing.BearingBlock;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.content.contraptions.bearing.IBearingBlockEntity;
import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.cctweaked.peripheral.FlapBearingPeripheral;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.FlapBearingPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.WingContraption;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class FlapBearingBlockEntity
extends OnShipBlockEntity
implements IBearingBlockEntity,
IReceiver,
IPacketHandler,
IHaveGoggleInformation,
IPlant {
    public static NetworkKey ANGLE = NetworkKey.create("angle");
    protected ControlledContraptionEntity physicalWing;
    protected LerpedFloat clientAnimatedAngle = LerpedFloat.angular();
    protected float angle;
    protected float adjustSpeed;
    protected boolean running;
    private final FlapBearingPlant plant = new FlapBearingPlant(this);
    private FlapBearingPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private final DirectReceiver receiver = new DirectReceiver();

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new FlapBearingPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public LerpedFloat getClientAnimatedAngle() {
        return this.clientAnimatedAngle;
    }

    public void assemble() {
        if (this.isAssembled()) {
            return;
        }
        if (this.f_58857_ == null || !(this.f_58857_.m_8055_(this.f_58858_).m_60734_() instanceof BearingBlock)) {
            return;
        }
        Direction direction = (Direction)this.m_58900_().m_61143_((Property)BearingBlock.FACING);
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
        this.physicalWing = ControlledContraptionEntity.create((Level)this.f_58857_, (IControlContraption)this, (Contraption)wingContraption);
        BlockPos anchor = this.f_58858_.m_121945_(direction);
        this.physicalWing.m_6034_((double)anchor.m_123341_(), (double)anchor.m_123342_(), (double)anchor.m_123343_());
        this.physicalWing.setRotationAxis(direction.m_122434_());
        this.f_58857_.m_7967_((Entity)this.physicalWing);
        AllSoundEvents.CONTRAPTION_ASSEMBLE.playOnServer(this.f_58857_, (Vec3i)this.f_58858_);
        this.angle = 0.0f;
        this.sendData();
    }

    public void disassemble() {
        if (!this.isAssembled()) {
            return;
        }
        this.angle = 0.0f;
        this.running = false;
        this.physicalWing.disassemble();
        AllSoundEvents.CONTRAPTION_DISASSEMBLE.playOnServer(this.f_58857_, (Vec3i)this.f_58858_);
        this.physicalWing = null;
        this.sendData();
    }

    public boolean isAssembled() {
        return this.physicalWing != null;
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.syncForNear(true, ANGLE, FIELD);
        if (this.physicalWing != null) {
            this.sendData();
        }
    }

    public void destroy() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            this.disassemble();
        }
        super.destroy();
    }

    @Override
    public void remove() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            this.disassemble();
        }
        super.remove();
    }

    @Override
    public void tick() {
        super.tick();
        if (this.physicalWing == null) {
            return;
        }
        this.applyRotation();
        this.tickAnimationData();
    }

    public void invalidate() {
        super.invalidate();
        if (this.peripheralCap != null) {
            this.peripheralCap.invalidate();
            this.peripheralCap = null;
        }
    }

    protected void applyRotation() {
        float wingAngle;
        if (this.f_58857_ == null) {
            return;
        }
        float f = wingAngle = this.f_58857_.f_46443_ ? this.clientAnimatedAngle.getValue() : this.angle;
        if (this.physicalWing == null) {
            return;
        }
        this.physicalWing.setAngle(wingAngle);
        BlockState blockState = this.m_58900_();
        if (blockState.m_61138_((Property)BlockStateProperties.f_61372_)) {
            this.physicalWing.setRotationAxis(((Direction)blockState.m_61143_((Property)BlockStateProperties.f_61372_)).m_122434_());
        }
    }

    public boolean isAttachedTo(AbstractContraptionEntity contraption) {
        return contraption == this.physicalWing;
    }

    public void attach(ControlledContraptionEntity contraption) {
        BlockState blockState = this.m_58900_();
        if (!(contraption.getContraption() instanceof BearingContraption)) {
            return;
        }
        if (!blockState.m_61138_((Property)BearingBlock.FACING)) {
            return;
        }
        this.physicalWing = contraption;
        this.m_6596_();
        BlockPos anchor = this.f_58858_.m_121945_((Direction)blockState.m_61143_((Property)BearingBlock.FACING));
        this.physicalWing.m_6034_((double)anchor.m_123341_(), (double)anchor.m_123342_(), (double)anchor.m_123343_());
        if (!this.f_58857_.f_46443_) {
            this.sendData();
        }
    }

    public void onStall() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            this.sendData();
        }
    }

    public boolean isValid() {
        return this.m_58901_();
    }

    public BlockPos getBlockPosition() {
        return this.m_58899_();
    }

    public float getInterpolatedAngle(float partialTicks) {
        return Mth.m_14179_((float)partialTicks, (float)this.angle, (float)(this.angle + this.adjustSpeed * 0.05f));
    }

    public boolean isWoodenTop() {
        return false;
    }

    public void setAngle(float v) {
        this.setAngle((double)v);
    }

    public void setAngle(double forcedAngle) {
        this.angle = MathUtils.angleReset((float)forcedAngle);
    }

    public double getAngle() {
        return this.angle;
    }

    private void tickAnimationData() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            return;
        }
        this.clientAnimatedAngle.chase((double)this.angle, 0.1, LerpedFloat.Chaser.EXP);
        this.clientAnimatedAngle.tickChaser();
    }

    protected void displayScreen(ServerPlayer player) {
        double angle = this.getAngle();
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(angle).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return this.receiver().makeToolTip(tooltip, isPlayerSneaking);
    }

    @Override
    public String receiverName() {
        return "Wing Controller";
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        if (packet.getType() == RegisteredPacketType.SETTING_0) {
            double angle = packet.getDoubles().get(0);
            this.setAngle((float)angle);
        }
    }

    public void setAssemble(boolean toAssemble) {
        if (toAssemble) {
            this.assemble();
        } else {
            this.disassemble();
        }
    }

    public FlapBearingBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.buildRegistry(ANGLE).withBasic(SerializePort.of(this::getAngle, this::setAngle, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.panel().registerUnit(SharedKeys.ASSEMBLE, this::assemble);
        this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::disassemble);
        this.receiver().register(new NumericField(this::getAngle, this::setAngle, "angle"), new DirectReceiver.InitContext(SlotType.DEGREE, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), 8).register(new NumericField(() -> this.isAssembled() ? 1.0 : 0.0, t -> {
            if (t > 0.001) {
                this.assemble();
            } else {
                this.disassemble();
            }
        }, "assembly"), new DirectReceiver.InitContext(SlotType.IS_ASSEMBLED, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), 2);
        this.lazyTickRate = 3;
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }
}

