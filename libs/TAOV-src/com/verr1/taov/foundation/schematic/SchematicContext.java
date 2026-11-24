package com.verr1.taov.foundation.schematic;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.unstable.AIServer;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;

public class SchematicContext {
   private final TaovSchematic schematic;
   private final BlockPos currentCenter;
   private final ServerLevel currentLevel;

   public SchematicContext(TaovSchematic schematic, BlockPos currentCenter, ServerLevel currentLevel) {
      this.schematic = schematic;
      this.currentCenter = currentCenter;
      this.currentLevel = currentLevel;
   }

   public WorldBlockPos center() {
      return WorldBlockPos.of(this.currentLevel, this.currentCenter);
   }

   public ServerShip ship() {
      return AIServer.MANAGER.getShipAt(this.center()).orElse(null);
   }

   public boolean isValid() {
      return Optional.ofNullable(this.ship()).map(Ship::getShipAABB).isPresent();
   }

   public BlockPos currentCenter() {
      return this.currentCenter;
   }

   public ServerLevel currentLevel() {
      return this.currentLevel;
   }

   public TaovSchematic schematic() {
      return this.schematic;
   }

   public BlockPos toWorld(BlockPos schematicOffsetPosition) {
      return schematicOffsetPosition.m_121955_(this.currentCenter);
   }

   public BlockPos toOffset(BlockPos schematicOffsetPosition) {
      return schematicOffsetPosition.m_7918_(-this.currentCenter.m_123341_(), -this.currentCenter.m_123342_(), -this.currentCenter.m_123343_());
   }

   public static class RoutineCallback {
      RoutineCallbackAction action = RoutineCallbackAction.CONTINUE;

      public void setAction(RoutineCallbackAction action) {
         this.action = action;
      }

      public RoutineCallbackAction getAction() {
         return this.action;
      }
   }

   @FunctionalInterface
   public interface RoutineOperation {
      void accept(ServerLevel var1, BlockPos var2, @NotNull BlockState var3, @Nullable CompoundTag var4, SchematicContext.RoutineCallback var5);
   }
}
