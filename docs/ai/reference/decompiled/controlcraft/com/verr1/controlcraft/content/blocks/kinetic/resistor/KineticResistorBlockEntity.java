/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
 *  com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity
 *  com.simibubi.create.foundation.blockEntity.SmartBlockEntity
 *  com.simibubi.create.foundation.utility.Couple
 *  com.simibubi.create.infrastructure.config.AllConfigs
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.kinetic.resistor;

import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.simibubi.create.content.kinetics.transmission.SplitShaftBlockEntity;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.infrastructure.config.AllConfigs;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.cctweaked.peripheral.KineticResistorPeripheral;
import com.verr1.controlcraft.foundation.api.IOnShipBlockEntity;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.ResistorPlant;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.handler.NetworkHandler;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class KineticResistorBlockEntity
extends SplitShaftBlockEntity
implements IReceiver,
INetworkHandle,
IPlant,
IOnShipBlockEntity {
    public static final NetworkKey RATIO = NetworkKey.create("ratio");
    private double ratio = 1.0;
    private final DirectReceiver receiver = new DirectReceiver();
    private final NetworkHandler handler = new NetworkHandler((SmartBlockEntity)this);
    private final ResistorPlant plant = new ResistorPlant(this);
    private KineticResistorPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @Override
    public String receiverName() {
        return "resistor";
    }

    public KineticResistorBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.handler.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.handler.buildRegistry(RATIO).withBasic(SerializePort.of(this::ratio, this::setRatio, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.handler.buildRegistry(SharedKeys.COMPONENT_NAME).withBasic(SerializePort.of(this::getName, this::setName, SerializeUtils.STRING)).withClient(ClientBuffer.STRING.get()).register();
        this.receiver().register(new NumericField(this::ratio, this::setRatio, "Ratio"), new DirectReceiver.InitContext(SlotType.RATIO, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), new DirectReceiver.InitContext(SlotType.RATIO, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), new DirectReceiver.InitContext(SlotType.RATIO, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), new DirectReceiver.InitContext(SlotType.RATIO, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), new DirectReceiver.InitContext(SlotType.RATIO, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), new DirectReceiver.InitContext(SlotType.RATIO, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)));
    }

    public void lazyTick() {
        super.lazyTick();
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.tickBus();
    }

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new KineticResistorPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public int getFlickerScore() {
        return 0;
    }

    public double ratio() {
        return this.ratio;
    }

    public void setRatio(double ratio) {
        this.setRatioOnly(ratio);
        this.refreshKinetics();
    }

    private void refreshKinetics() {
        if (this.m_58901_()) {
            return;
        }
        this.detachKinetics();
        this.attachKinetics();
    }

    private void setRatioOnly(double ratio) {
        this.ratio = MathUtils.clamp(ratio, 2.0);
        this.m_6596_();
    }

    public float getRotationSpeedModifier(Direction face) {
        if (this.hasSource() && face == ((Direction)this.m_58900_().m_61143_((Property)DirectionalKineticBlock.FACING)).m_122424_()) {
            return this.clampedModifier();
        }
        return 1.0f;
    }

    public float clampedModifier() {
        if ((double)Math.abs(this.getTheoreticalSpeed()) < 1.0E-4) {
            return 0.0f;
        }
        float newSpeed = Math.min(this.getTheoreticalSpeed() * (float)this.ratio, (float)((Integer)AllConfigs.server().kinetics.maxRotationSpeed.get()).intValue());
        return (float)((int)newSpeed) / this.getTheoreticalSpeed();
    }

    protected void read(CompoundTag compound, boolean clientPacket) {
        super.read(compound, clientPacket);
        this.handler.onRead(compound, clientPacket);
    }

    protected void write(CompoundTag compound, boolean clientPacket) {
        super.write(compound, clientPacket);
        this.handler.onWrite(compound, clientPacket);
    }

    @Override
    public NetworkHandler handler() {
        return this.handler;
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }

    @Override
    public Level level() {
        return this.f_58857_;
    }

    @Override
    public BlockPos blockPos() {
        return this.m_58899_();
    }
}

