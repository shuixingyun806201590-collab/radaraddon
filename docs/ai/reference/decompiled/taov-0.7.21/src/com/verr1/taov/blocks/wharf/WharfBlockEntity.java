package com.verr1.taov.blocks.wharf;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.TaovIslandBase;
import com.verr1.taov.foundation.constants.TaovNetKeys;
import com.verr1.taov.foundation.data.TaovTeamShipsData;
import com.verr1.taov.foundation.data.TaovTeamShipsStorage;
import com.verr1.taov.misc.track.ProjectileTracker;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.util.TaovShipUtils;
import com.verr1.taov.util.TaovTeamShipsUtils;
import com.verr1.taov.util.TaovTeamUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;

public class WharfBlockEntity extends TaovIslandBase {
   BlockPos offset = BlockPos.f_121853_;

   public WharfBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
      this.registerSynchronizable(this::getOffset, this::setOffset, SerializeUtils.BLOCK_POS, TaovNetKeys.OFFSET);
   }

   public void initializeOffset(BlockState state) {
      if (state != null && state.m_60734_() instanceof WharfBlock && state.m_61138_(HorizontalDirectionalBlock.f_54117_)) {
         Direction facing = (Direction)state.m_61143_(HorizontalDirectionalBlock.f_54117_);
         this.setOffset(BlockPos.f_121853_.m_5484_(facing.m_122424_(), 15));
         this.m_6596_();
      }
   }

   public void setShipHarbor(long shipId) {
      TaovTeamShipsStorage shipsStorage = TaovTeamShipsStorage.get(this.level());
      TaovTeamShipsData shipData = shipsStorage.get(shipId);
      if (shipData != null) {
         Optional<ServerShip> shipOpt = AIServer.MANAGER.getShipOf(shipId);
         if (!shipOpt.isEmpty()) {
            ServerShip ship = shipOpt.get();
            Vector3dc shipPos = ship.getTransform().getPositionInWorld();
            if (!(shipPos.distance(this.position()) > 300.0)) {
               shipData.harborPos = this.m_58899_();
               shipData.hasHarbor = true;
               shipsStorage.m_77762_();
            }
         }
      }
   }

   public void catchShipBack(long shipId) {
      Optional<ServerShip> shipOpt = AIServer.MANAGER.getShipOf(shipId);
      if (shipOpt.isPresent()) {
         ServerShip ship = shipOpt.get();
         Vector3dc shipPos = ship.getTransform().getPositionInWorld();
         if (shipPos.y() < 30.0) {
            Vec3 targetPos = new Vec3(shipPos.x(), 80.0, shipPos.z());
            TaovShipUtils.teleportShip(this.level(), ship, targetPos);
         }
      }
   }

   public void setShipStatic(long shipId, boolean toStatic) {
      Optional<ServerShip> shipOpt = AIServer.MANAGER.getShipOf(shipId);
      if (!shipOpt.isEmpty()) {
         ServerShip ship = shipOpt.get();
         Vector3dc shipPos = ship.getTransform().getPositionInWorld();
         if (!(shipPos.distance(this.position()) > 300.0)) {
            BlockPos currentPos = this.m_58899_();
            double dist = ship.getTransform()
               .getPositionInWorld()
               .distanceSquared((double)currentPos.m_123341_(), (double)currentPos.m_123342_(), (double)currentPos.m_123343_());
            if (!(dist > 90000.0)) {
               ship.setStatic(toStatic);
            }
         }
      }
   }

   public void teleportShipBack(ServerShip ship) {
      BlockPos selfPos = this.m_58899_();
      Vec3 teleportPos = new Vec3(
         (double)(selfPos.m_123341_() + this.offset.m_123341_()),
         (double)(90 + this.offset.m_123342_()),
         (double)(selfPos.m_123343_() + this.offset.m_123343_())
      );
      List<ServerPlayer> players = ProjectileTracker.dragBy(ship.getId(), this.level());
      players.forEach(p -> {
         p.m_6330_(SoundEvents.f_11852_, SoundSource.AMBIENT, 2.0F, 1.0F);
         p.m_6021_(teleportPos.m_7096_(), teleportPos.m_7098_() + 5.0, teleportPos.m_7094_());
      });
      ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> TaovShipUtils.teleportShip(this.level(), ship, teleportPos), 30);
   }

   public void openScreen(ServerPlayer player) {
      if (!this.isOnShip()) {
         String playerKey = TaovTeamUtils.getPlayerDataKey(player);
         List<TaovTeamShipsData> teamShips = TaovTeamShipsUtils.getShipsByTeam(playerKey, this.level());
         List<WharfShipEntry> entries = new ArrayList<>();
         List<Long> toRemove = new ArrayList<>();

         for (TaovTeamShipsData shipData : teamShips) {
            Optional<ServerShip> shipOpt = AIServer.MANAGER.getShipOf(shipData.shipId);
            if (shipOpt.isPresent()) {
               ServerShip ship = shipOpt.get();
               Vector3dc shipPos = ship.getTransform().getPositionInWorld();
               entries.add(new WharfShipEntry(shipData, new Vec3(shipPos.x(), shipPos.y(), shipPos.z()), true, ship.isStatic()));
            } else {
               toRemove.add(shipData.shipId);
            }
         }

         TaovTeamShipsStorage shipStorage = TaovTeamShipsStorage.get(this.level());

         for (long shipId : toRemove) {
            shipStorage.remove(shipId);
         }

         TaovNetworks.openWharfTo(player, this.m_58899_(), entries);
      }
   }

   @Override
   public void scheduledTickServer(long time, int timeGap) {
   }

   @Override
   public void lazyTickServer() {
   }

   public BlockPos getOffset() {
      return this.offset;
   }

   public void setOffset(BlockPos offset) {
      this.offset = offset;
   }
}
