/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  org.jetbrains.annotations.Nullable
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.core.impl.game.ships.DummyShipWorldServer
 */
package com.verr1.controlcraft.foundation.api;

import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkBus;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.core.impl.game.ships.DummyShipWorldServer;

public interface IOnShipBlockEntity {
    public Level level();

    public BlockPos blockPos();

    default public String getDimensionID() {
        return Optional.ofNullable(this.level()).map(ValkyrienSkies::getDimensionId).orElse("");
    }

    default public long getGroundBodyID() {
        return Optional.ofNullable(this.level()).filter(ServerLevel.class::isInstance).map(ServerLevel.class::cast).map(ValkyrienSkies::getShipWorld).filter(sw -> !(sw instanceof DummyShipWorldServer)).map(ServerShipWorldCore::getDimensionToGroundBodyIdImmutable).map(m -> (Long)m.get(this.getDimensionID())).orElse(-1L);
    }

    default public void tickBus() {
        IOnShipBlockEntity iOnShipBlockEntity = this;
        if (iOnShipBlockEntity instanceof IPlant) {
            IPlant plant = (IPlant)((Object)iOnShipBlockEntity);
            NamedComponent device = plant.plant();
            Optional.ofNullable(this.getLoadedServerShip()).map(CimulinkBus::getOrCreate).ifPresent(bus -> bus.activate(this.getWorldBlockPos(), device, device.name()));
        }
    }

    default public WorldBlockPos getWorldBlockPos() {
        return WorldBlockPos.of(this.level(), this.blockPos());
    }

    @Nullable
    default public Ship getShipOn() {
        return ValkyrienSkies.getShipManagingBlock(this.level(), this.blockPos());
    }

    default public long getShipOrGroundID() {
        return Optional.ofNullable(this.getShipOn()).map(Ship::getId).orElse(this.getGroundBodyID());
    }

    @Nullable
    default public LoadedServerShip getLoadedServerShip() {
        if (this.level() == null || this.level().f_46443_) {
            return null;
        }
        return Optional.of(ValkyrienSkies.getShipWorld(this.level().m_7654_())).map(shipWorld -> (LoadedServerShip)shipWorld.getLoadedShips().getById(this.getShipOrGroundID())).orElse(null);
    }
}

