package com.verr1.taov.blocks.player_helm;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.taov.foundation.vs.attachments.FloaterAttachment;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.QueryableShipData;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.world.ServerShipWorld;

public class PlayerHelmFloaterBlock extends Block {
   public static final String ID = "adventure_floater";

   public PlayerHelmFloaterBlock(BlockBehaviour.Properties properties) {
      super(properties);
   }

   public void m_6807_(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
      super.m_6807_(state, level, pos, oldState, isMoving);
      if (!level.f_46443_) {
         Ship ship = this.getShipOn(level, pos);
         if (ship != null) {
            ServerShip lsShip = this.getLoadedServerShip((ServerLevel)level, ship);
            if (lsShip != null) {
               FloaterAttachment attachment = FloaterAttachment.getOrCreate(lsShip);
               attachment.addFloater();
            }
         }
      }
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
      super.m_6810_(state, level, pos, oldState, isMoving);
      if (!level.f_46443_) {
         Ship ship = this.getShipOn(level, pos);
         if (ship != null) {
            ServerShip lsShip = this.getLoadedServerShip((ServerLevel)level, ship);
            if (lsShip != null) {
               FloaterAttachment attachment = FloaterAttachment.getOrCreate(lsShip);
               attachment.removeFloater();
            }
         }
      }
   }

   @Nullable
   public Ship getShipOn(Level level, BlockPos pos) {
      return ValkyrienSkies.getShipManagingBlock(level, pos);
   }

   @Nullable
   public LoadedServerShip getLoadedServerShip(ServerLevel level, Ship ship) {
      if (level != null && !level.f_46443_) {
         MinecraftServer server = level.m_7654_();
         if (server == null) {
            return null;
         } else {
            ServerShipWorld shipWorld = ValkyrienSkies.getShipWorld(server);
            if (shipWorld == null) {
               return null;
            } else {
               QueryableShipData<LoadedServerShip> loadedShips = shipWorld.getLoadedShips();
               return loadedShips == null ? null : (LoadedServerShip)loadedShips.getById(ship.getId());
            }
         }
      } else {
         return null;
      }
   }
}
