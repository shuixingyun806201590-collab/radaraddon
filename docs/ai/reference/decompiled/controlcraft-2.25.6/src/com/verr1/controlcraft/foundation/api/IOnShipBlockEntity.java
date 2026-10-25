package com.verr1.controlcraft.foundation.api;

import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkBus;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Map;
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
   Level level();

   BlockPos blockPos();

   default String getDimensionID() {
      return Optional.ofNullable(this.level()).map(ValkyrienSkies::getDimensionId).orElse("");
   }

   default long getGroundBodyID() {
      return Optional.ofNullable(this.level())
         .filter(ServerLevel.class::isInstance)
         .map(ServerLevel.class::cast)
         .map(ValkyrienSkies::getShipWorld)
         .filter(sw -> !(sw instanceof DummyShipWorldServer))
         .<Map>map(ServerShipWorldCore::getDimensionToGroundBodyIdImmutable)
         .map(m -> (Long)m.get(this.getDimensionID()))
         .orElse(-1L);
   }

   default void tickBus() {
      if (this instanceof IPlant plant) {
         NamedComponent device = plant.plant();
         Optional.ofNullable(this.getLoadedServerShip())
            .map(CimulinkBus::getOrCreate)
            .ifPresent(bus -> bus.activate(this.getWorldBlockPos(), device, device.name(), plant.plantType(), plant.plantMetadata()));
      }
   }

   default WorldBlockPos getWorldBlockPos() {
      return WorldBlockPos.of(this.level(), this.blockPos());
   }

   @Nullable
   default Ship getShipOn() {
      return ValkyrienSkies.getShipManagingBlock(this.level(), this.blockPos());
   }

   default long getShipOrGroundID() {
      return Optional.ofNullable(this.getShipOn()).<Long>map(Ship::getId).orElse(this.getGroundBodyID());
   }

   @Nullable
   default LoadedServerShip getLoadedServerShip() {
      return this.level() != null && !this.level().f_46443_
         ? Optional.of(ValkyrienSkies.getShipWorld(this.level().m_7654_()))
            .map(shipWorld -> (LoadedServerShip)shipWorld.getLoadedShips().getById(this.getShipOrGroundID()))
            .orElse(null)
         : null;
   }
}
