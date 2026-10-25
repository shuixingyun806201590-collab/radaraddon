/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.content.kinetics.saw.SawBlock
 *  javax.annotation.Nullable
 *  net.minecraft.client.Minecraft
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBdc
 *  org.joml.primitives.AABBic
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.core.impl.game.ships.DummyShipWorldServer
 */
package com.verr1.controlcraft.content.blocks;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.saw.SawBlock;
import com.verr1.controlcraft.content.blocks.NetworkBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkBus;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkPorts;
import com.verr1.controlcraft.content.valkyrienskies.attachments.FlapForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.Observer;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.core.impl.game.ships.DummyShipWorldServer;

public abstract class OnShipBlockEntity
extends NetworkBlockEntity {
    public OnShipBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(SharedKeys.COMPONENT_NAME).withBasic(SerializePort.of(this::deviceName, this::setDeviceName, SerializeUtils.STRING)).withClient(ClientBuffer.STRING.get()).register();
    }

    public Vector3d positionModel() {
        return ValkyrienSkies.toJOML(this.m_58899_().m_252807_());
    }

    public Vector3d position() {
        return this.readSelf().s2wTransform().transformPosition(this.positionModel());
    }

    public Vector3d positionCenterModel() {
        return new Vector3d(this.readSelf().positionInShip());
    }

    public Vector3d positionCenter() {
        return new Vector3d(this.readSelf().position());
    }

    public double mass() {
        return Optional.ofNullable(this.getLoadedServerShip()).map(s -> s.getInertiaData().getMass()).orElse(this.readSelf().mass());
    }

    public Vector3d frontLocal() {
        return ValkyrienSkies.set(new Vector3d(), this.getDirection().m_122436_());
    }

    public Vector3d front() {
        return this.readSelf().s2wTransform().transformDirection(this.frontLocal());
    }

    public Vector3dc leftLocal() {
        return VSMathUtils.toJOML(this.leftDirection());
    }

    public Vector3d left() {
        return this.readSelf().s2wTransform().transformDirection(this.leftLocal(), new Vector3d());
    }

    public Vector3d upLocal() {
        return this.frontLocal().cross(this.leftLocal()).normalize();
    }

    public Vector3d up() {
        return this.readSelf().s2wTransform().transformDirection(this.upLocal());
    }

    @NotNull
    public Direction getDirection() {
        BlockState state = this.m_58900_();
        return state.m_61138_((Property)BlockStateProperties.f_61372_) ? (Direction)state.m_61143_((Property)BlockStateProperties.f_61372_) : (state.m_61138_((Property)BlockStateProperties.f_61374_) ? (Direction)state.m_61143_((Property)BlockStateProperties.f_61374_) : Direction.SOUTH);
    }

    public Direction leftDirection() {
        BlockState state = this.m_58900_();
        if (state.m_61138_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE)) {
            Direction direction = this.getDirection();
            boolean alignFirst = (Boolean)state.m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
            boolean flipped = false;
            if (state.m_61138_((Property)SawBlock.FLIPPED)) {
                flipped = (Boolean)state.m_61143_((Property)SawBlock.FLIPPED);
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
        return VSMathUtils.left(this.getDirection());
    }

    public Vector3d geometricPositionModel() {
        AABBic aabb = this.aabbModel();
        if (aabb == null) {
            return this.positionModel();
        }
        return aabb.center(new Vector3d());
    }

    public Vector3d geometricPosition() {
        return this.readSelf().s2wTransform().transformPosition(this.geometricPositionModel());
    }

    @Nullable
    public AABBic aabbModel() {
        return Optional.ofNullable(this.getShipOn()).map(Ship::getShipAABB).orElse(null);
    }

    @Nullable
    public AABBdc aabb() {
        return Optional.ofNullable(this.getShipOn()).map(Ship::getWorldAABB).orElse(null);
    }

    public void setDeviceName(String name) {
        OnShipBlockEntity onShipBlockEntity = this;
        if (onShipBlockEntity instanceof IPlant) {
            IPlant plant = (IPlant)((Object)onShipBlockEntity);
            plant.setName(name);
        }
    }

    public String deviceName() {
        OnShipBlockEntity onShipBlockEntity = this;
        if (onShipBlockEntity instanceof IPlant) {
            IPlant plant = (IPlant)((Object)onShipBlockEntity);
            return plant.getName();
        }
        return "";
    }

    public Optional<CimulinkPorts> linkStorage() {
        return Optional.ofNullable(this.getLoadedServerShip()).map(CimulinkPorts::getOrCreate);
    }

    public Vector3d getBaseVelocity() {
        return Optional.ofNullable(this.getShipOn()).map(ship -> {
            ShipPhysics p = this.readSelf();
            Vector3dc sv_wc = p.velocity();
            Vector3dc sw_wc = p.omega();
            Vector3dc s_sc = p.positionInShip();
            Vector3d p_sc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
            Vector3d r_sc = new Vector3d((Vector3dc)p_sc).sub(s_sc);
            Vector3d r_wc = p.s2wTransform().transformDirection((Vector3dc)r_sc, new Vector3d());
            return new Vector3d(sv_wc).add((Vector3dc)new Vector3d(sw_wc).cross((Vector3dc)r_wc));
        }).orElse(new Vector3d());
    }

    @NotNull
    public ShipPhysics readSelf() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return ShipPhysics.of(this.getShipOn());
        }
        return Optional.ofNullable(this.getLoadedServerShip()).filter(s -> !s.isStatic()).map(Observer::getOrCreate).map(Observer::read).orElseGet(() -> ShipPhysics.of((ServerShip)this.getLoadedServerShip()));
    }

    public boolean isOnShip() {
        return this.getShipOn() != null;
    }

    @Nullable
    public LoadedServerShip getLoadedServerShip() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return null;
        }
        return Optional.of(ValkyrienSkies.getShipWorld(this.f_58857_.m_7654_())).map(shipWorld -> (LoadedServerShip)shipWorld.getLoadedShips().getById(this.getShipOrGroundID())).orElse(null);
    }

    @OnlyIn(value=Dist.CLIENT)
    @Nullable
    public ClientShip getClientShip() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            return null;
        }
        return Optional.of(ValkyrienSkies.getShipWorld(Minecraft.m_91087_())).map(shipWorld -> (ClientShip)shipWorld.getLoadedShips().getById(this.getShipOrGroundID())).orElse(null);
    }

    @Nullable
    public Ship getShipOn() {
        return ValkyrienSkies.getShipManagingBlock(this.f_58857_, this.m_58899_());
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.tickBus();
    }

    protected void tickBus() {
        OnShipBlockEntity onShipBlockEntity = this;
        if (onShipBlockEntity instanceof IPlant) {
            IPlant plant = (IPlant)((Object)onShipBlockEntity);
            NamedComponent device = plant.plant();
            Optional.ofNullable(this.getLoadedServerShip()).map(CimulinkBus::getOrCreate).ifPresent(bus -> bus.activate(this.getWorldBlockPos(), device, device.name()));
        }
    }

    public String getDimensionID() {
        return Optional.ofNullable(this.f_58857_).map(ValkyrienSkies::getDimensionId).orElse("");
    }

    public long getGroundBodyID() {
        return Optional.ofNullable(this.f_58857_).filter(ServerLevel.class::isInstance).map(ServerLevel.class::cast).map(ValkyrienSkies::getShipWorld).filter(sw -> !(sw instanceof DummyShipWorldServer)).map(ServerShipWorldCore::getDimensionToGroundBodyIdImmutable).map(m -> (Long)m.get(this.getDimensionID())).orElse(-1L);
    }

    public long getShipOrGroundID() {
        return Optional.ofNullable(this.getShipOn()).map(Ship::getId).orElse(this.getGroundBodyID());
    }

    @Nullable
    public Vector3dc[] debug_lastTickFlapControls() {
        LoadedServerShip ship = this.getLoadedServerShip();
        if (ship == null) {
            return null;
        }
        return FlapForceInducer.getOrCreate((ServerShip)ship).lastTickControl();
    }
}

