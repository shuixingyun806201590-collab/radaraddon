/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.content.blocks.anchor;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.valkyrienskies.attachments.AnchorForceInducer;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.logical.LogicalAnchor;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;

public class AnchorBlockEntity
extends OnShipBlockEntity
implements IPacketHandler {
    public static NetworkKey AIR_RESISTANCE = NetworkKey.create("air_resistance");
    public static NetworkKey EXTRA_GRAVITY = NetworkKey.create("extra_gravity");
    public static NetworkKey ROTATIONAL_RESISTANCE = NetworkKey.create("rotational_resistance");
    public static NetworkKey RESISTANCE_AT_POS = NetworkKey.create("air_resistance_at_pos");
    public static NetworkKey GRAVITY_AT_POS = NetworkKey.create("extra_gravity_at_pos");
    public static NetworkKey SQUARE_DRAG = NetworkKey.create("square_drag");
    private double airResistance = 0.0;
    private double extraGravity = 0.0;
    private double rotationalResistance = 0.0;
    private boolean airResistanceAtPos = false;
    private boolean squareDrag = false;
    public boolean extraGravityAtPos = false;

    public double getAirResistance() {
        return this.airResistance;
    }

    public void setAirResistance(double airResistance) {
        this.airResistance = MathUtils.clamp(airResistance, 0.0, 1.0);
    }

    public double getExtraGravity() {
        return this.extraGravity;
    }

    public void setExtraGravity(double extraGravity) {
        this.extraGravity = extraGravity;
    }

    public double getRotationalResistance() {
        return this.rotationalResistance;
    }

    public void setRotationalResistance(double rotationalResistance) {
        this.rotationalResistance = MathUtils.clamp(rotationalResistance, 0.0, 1.0);
    }

    public boolean squareDrag() {
        return this.squareDrag;
    }

    public void setSquareDrag(boolean squareDrag) {
        this.squareDrag = squareDrag;
    }

    public boolean isExtraGravityAtPos() {
        return this.extraGravityAtPos;
    }

    public void setExtraGravityAtPos(boolean extraGravityAtPos) {
        this.extraGravityAtPos = extraGravityAtPos;
    }

    public boolean isAirResistanceAtPos() {
        return this.airResistanceAtPos;
    }

    public void setAirResistanceAtPos(boolean airResistanceAtPos) {
        this.airResistanceAtPos = airResistanceAtPos;
    }

    public AnchorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(AIR_RESISTANCE).withBasic(SerializePort.of(this::getAirResistance, this::setAirResistance, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).register();
        this.buildRegistry(EXTRA_GRAVITY).withBasic(SerializePort.of(this::getExtraGravity, this::setExtraGravity, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).register();
        this.buildRegistry(ROTATIONAL_RESISTANCE).withBasic(SerializePort.of(this::getRotationalResistance, this::setRotationalResistance, SerializeUtils.DOUBLE)).withClient(new ClientBuffer<Double>(SerializeUtils.DOUBLE, Double.class)).register();
        this.buildRegistry(RESISTANCE_AT_POS).withBasic(SerializePort.of(this::isAirResistanceAtPos, this::setAirResistanceAtPos, SerializeUtils.BOOLEAN)).withClient(new ClientBuffer<Boolean>(SerializeUtils.BOOLEAN, Boolean.class)).register();
        this.buildRegistry(GRAVITY_AT_POS).withBasic(SerializePort.of(this::isExtraGravityAtPos, this::setExtraGravityAtPos, SerializeUtils.BOOLEAN)).withClient(new ClientBuffer<Boolean>(SerializeUtils.BOOLEAN, Boolean.class)).register();
        this.buildRegistry(SQUARE_DRAG).withBasic(SerializePort.of(this::squareDrag, this::setSquareDrag, SerializeUtils.BOOLEAN)).withClient(new ClientBuffer<Boolean>(SerializeUtils.BOOLEAN, Boolean.class)).register();
    }

    @Override
    public void tickServer() {
        this.syncAttachInducer();
    }

    public void syncAttachInducer() {
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getLoadedServerShip()).map(AnchorForceInducer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), this::getLogicalAnchor));
    }

    public void displayScreen(ServerPlayer player) {
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(this.airResistance).withDouble(this.extraGravity).withDouble(this.rotationalResistance).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        if (packet.getType() == RegisteredPacketType.SETTING_0) {
            this.airResistance = packet.getDoubles().get(0);
            this.extraGravity = packet.getDoubles().get(1);
            this.rotationalResistance = packet.getDoubles().get(2);
        }
    }

    public LogicalAnchor getLogicalAnchor() {
        return new LogicalAnchor(this.airResistance, this.extraGravity, this.rotationalResistance, WorldBlockPos.of(this.f_58857_, this.m_58899_()), this.isAirResistanceAtPos(), this.isExtraGravityAtPos(), this.squareDrag());
    }
}

