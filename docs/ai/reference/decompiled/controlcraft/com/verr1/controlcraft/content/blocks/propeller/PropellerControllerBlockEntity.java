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
 *  net.minecraft.core.Vec3i
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  net.minecraftforge.network.NetworkEvent$Context
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.propeller;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.propeller.PropellerBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.PropellerControllerPeripheral;
import com.verr1.controlcraft.content.valkyrienskies.attachments.PropellerForceInducer;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.PropellerPlant;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.logical.LogicalPropeller;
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
import com.verr1.controlcraft.utils.SerializeUtils;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class PropellerControllerBlockEntity
extends OnShipBlockEntity
implements IPacketHandler,
IHaveGoggleInformation,
IReceiver,
IPlant {
    private double lastSentSpeed = Double.NaN;
    public boolean hasAttachedPropeller = false;
    public SynchronizedField<Double> rotationalSpeed = new SynchronizedField<Double>(0.0);
    public double attachedPropellerThrustRatio = 0.0;
    public double attachedPropellerTorqueRatio = 0.0;
    private PropellerControllerPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;
    private final PropellerPlant plant;
    private final DirectReceiver receiver = new DirectReceiver();

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new PropellerControllerPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.syncAttachedPropeller();
        this.syncAttachedInducer();
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
    }

    public PropellerControllerBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.plant = new PropellerPlant(this);
        this.buildRegistry(SharedKeys.VALUE).withBasic(SerializePort.of(this.rotationalSpeed::read, this.rotationalSpeed::write, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.receiver.register(new NumericField(this::getTargetSpeed, this::setTargetSpeed, "Speed"), new DirectReceiver.InitContext(SlotType.SPEED, (Couple<Double>)Couple.create((Object)0.0, (Object)64.0)), 8);
    }

    public void syncAttachedPropeller() {
        if (this.f_58857_ == null) {
            return;
        }
        Vec3i direction = ((Direction)this.m_58900_().m_61143_((Property)BlockStateProperties.f_61372_)).m_122436_();
        BlockPos propellerPos = this.m_58899_().m_121955_((Vec3i)new BlockPos(direction.m_123341_(), direction.m_123342_(), direction.m_123343_()));
        BlockEntity attachedBlockEntity = this.f_58857_.getExistingBlockEntity(propellerPos);
        this.hasAttachedPropeller = attachedBlockEntity instanceof PropellerBlockEntity;
        if (!this.hasAttachedPropeller) {
            return;
        }
        PropellerBlockEntity propeller = (PropellerBlockEntity)attachedBlockEntity;
        propeller.setVisualRotationalSpeed(this.rotationalSpeed.read());
        double currentSpeed = this.rotationalSpeed.read();
        if (Double.compare(currentSpeed, this.lastSentSpeed) != 0) {
            this.lastSentSpeed = currentSpeed;
            propeller.setVisualRotationalSpeed(currentSpeed);
        }
        this.attachedPropellerTorqueRatio = propeller.getTorqueRatio();
        this.attachedPropellerThrustRatio = propeller.getThrustRatio();
    }

    public boolean canDrive() {
        return this.hasAttachedPropeller;
    }

    public double getTargetSpeed() {
        return this.rotationalSpeed.read();
    }

    public void syncAttachedInducer() {
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getLoadedServerShip()).map(PropellerForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalPropeller));
    }

    @Override
    public void remove() {
        super.remove();
        this.setTargetSpeed(0.0);
        this.syncAttachedPropeller();
    }

    public void setTargetSpeed(double speed) {
        this.rotationalSpeed.write(speed);
    }

    @Nullable
    public LogicalPropeller getLogicalPropeller() {
        if (!this.isOnShip()) {
            return null;
        }
        return new LogicalPropeller(this.canDrive(), this.frontLocal(), this.getTargetSpeed(), this.attachedPropellerThrustRatio, this.attachedPropellerTorqueRatio, WorldBlockPos.of(this.f_58857_, this.m_58899_()));
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        return this.receiver().makeToolTip(tooltip, isPlayerSneaking);
    }

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @Override
    public String receiverName() {
        return "propeller controller";
    }

    public void displayScreen(ServerPlayer player) {
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(this.rotationalSpeed.read()).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        if (packet.getType() == RegisteredPacketType.SETTING_0) {
            double speed = packet.getDoubles().get(0);
            this.setTargetSpeed(speed);
        }
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }
}

